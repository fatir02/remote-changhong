param(
    [string]$Sdk = "$env:LOCALAPPDATA/Android/Sdk",
    [string]$Jdk = $env:JAVA_HOME,
    [string]$BuildDirectory = (Join-Path $PSScriptRoot '.local-build'),
    [string]$OutputDirectory = (Join-Path $PSScriptRoot 'dist')
)
$ErrorActionPreference = 'Stop'
if (-not $Jdk) {
    $studioJdk = Join-Path $env:ProgramFiles 'Android/Android Studio/jbr'
    if (Test-Path "$studioJdk/bin/javac.exe") {
        $Jdk = $studioJdk
    } else {
        $javac = Get-Command javac -ErrorAction Stop
        $Jdk = Split-Path (Split-Path $javac.Source)
    }
}
$javaBin = Join-Path $Jdk 'bin'
if (-not (Test-Path "$javaBin/javac.exe")) { throw 'JDK tidak ditemukan. Gunakan parameter -Jdk.' }
$tools = Join-Path $Sdk 'build-tools/36.0.0'
$android = Join-Path $Sdk 'platforms/android-36/android.jar'
$root = $PSScriptRoot
$build = $BuildDirectory
New-Item -ItemType Directory -Force $build, $OutputDirectory | Out-Null
$build = (Resolve-Path $build).Path
$output = (Resolve-Path $OutputDirectory).Path
$env:CHANGHONG_BUILD_PASSWORD = [guid]::NewGuid().ToString('N')
$key = Join-Path $build 'local-signing.p12'
# Preserve the existing signing key for subsequent builds.
$passwordFile = Join-Path $build 'signing-password.txt'
if (Test-Path $passwordFile) {
    $env:CHANGHONG_BUILD_PASSWORD = Get-Content -Raw $passwordFile
} else {
    [IO.File]::WriteAllText($passwordFile, $env:CHANGHONG_BUILD_PASSWORD)
    & "$javaBin/keytool.exe" -genkeypair -keystore $key -storepass:env CHANGHONG_BUILD_PASSWORD -keypass:env CHANGHONG_BUILD_PASSWORD -alias remote -dname 'CN=Remote Changhong Local' -keyalg RSA -keysize 2048 -validity 3650 2>&1 | Out-Null
    if ($LASTEXITCODE) { throw 'Pembuatan signing key gagal' }
}
foreach ($module in @('app','tv')) {
    $out = Join-Path $build $module
    New-Item -ItemType Directory -Force "$out/classes","$out/dex","$out/generated" | Out-Null
    $classesRoot = (Resolve-Path "$out/classes").Path
    Get-ChildItem -LiteralPath $classesRoot -Recurse -File -Filter '*.class' | ForEach-Object {
        if (-not $_.FullName.StartsWith($classesRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
            throw 'Lokasi class berada di luar direktori build'
        }
        Remove-Item -LiteralPath $_.FullName
    }
    $src = Join-Path $root "$module/src/main"
    $manifest = [IO.File]::ReadAllText("$src/AndroidManifest.xml")
    $package = if ($module -eq 'app') {'id.pribadi.remote'} else {'id.pribadi.tv'}
    $manifest = $manifest.Replace('<manifest xmlns:',"<manifest package=""$package"" xmlns:")
    [IO.File]::WriteAllText("$out/AndroidManifest.xml",$manifest)
    $resources = @()
    if (Test-Path "$src/res") {
        & "$tools/aapt2.exe" compile --dir "$src/res" -o "$out/compiled.zip"
        if ($LASTEXITCODE) { throw 'Kompilasi resource gagal' }
        $resources = @("$out/compiled.zip")
    }
    & "$tools/aapt2.exe" link @resources --java "$out/generated" -I $android --manifest "$out/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 --version-code 6 --version-name 0.2.4 -o "$out/resources.apk"
    if ($LASTEXITCODE) { throw 'AAPT gagal' }
    $sources = @(Get-ChildItem "$src/java","$out/generated" -Recurse -Filter '*.java' | ForEach-Object {$_.FullName})
    & "$javaBin/javac.exe" -encoding UTF-8 -source 17 -target 17 -classpath $android -d "$out/classes" @sources
    if ($LASTEXITCODE) { throw 'Kompilasi Java gagal' }
    $classes = @(Get-ChildItem "$out/classes" -Recurse -Filter '*.class' | ForEach-Object {$_.FullName})
    $env:JAVA_HOME = Split-Path $javaBin
    & "$tools/d8.bat" --lib $android --min-api 26 --output "$out/dex" @classes
    if ($LASTEXITCODE) { throw 'DEX gagal' }
    Copy-Item "$out/resources.apk" "$out/unsigned.apk" -Force
    & "$javaBin/jar.exe" uf "$out/unsigned.apk" -C "$out/dex" classes.dex
    & "$tools/zipalign.exe" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
    $name = if ($module -eq 'app') {'Remote-Changhong.apk'} else {'Pendamping-TV.apk'}
    & "$tools/apksigner.bat" sign --ks $key --ks-pass env:CHANGHONG_BUILD_PASSWORD --key-pass env:CHANGHONG_BUILD_PASSWORD --out "$output/$name" "$out/aligned.apk"
    if ($LASTEXITCODE) { throw 'Penandatanganan gagal' }
    & "$tools/apksigner.bat" verify "$output/$name"
    if ($LASTEXITCODE) { throw 'Verifikasi APK gagal' }
    Write-Output "$name berhasil dibuat dan diverifikasi"
}
Remove-Item Env:CHANGHONG_BUILD_PASSWORD
