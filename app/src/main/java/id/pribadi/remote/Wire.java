package id.pribadi.remote;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Minimal protobuf wire codec for the Android TV Remote v2 messages. */
final class Wire {
    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part,0,part.length);
        return out.toByteArray();
    }
    static byte[] var(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        do {
            int next = (int)(value & 127);
            value >>>= 7;
            out.write(value == 0 ? next : next | 128);
        } while (value != 0);
        return out.toByteArray();
    }
    static byte[] number(int field, long value) { return join(var(field << 3),var(value)); }
    static byte[] bytes(int field, byte[] value) {
        return join(var((field << 3)|2),var(value.length),value);
    }
    static byte[] text(int field, String value) {
        return bytes(field,value.getBytes(StandardCharsets.UTF_8));
    }
    static long readVar(InputStream in) throws IOException {
        long value=0;
        for(int shift=0;shift<64;shift+=7) {
            int b=in.read();
            if(b<0) throw new EOFException();
            value|=(long)(b&127)<<shift;
            if((b&128)==0) return value;
        }
        throw new IOException("Varint terlalu panjang");
    }
    static Map<Integer,Object> parse(byte[] data) throws IOException {
        Map<Integer,Object> fields=new HashMap<>();
        ByteArrayInputStream in=new ByteArrayInputStream(data);
        while(in.available()>0) {
            int tag=(int)readVar(in);
            int type=tag&7;
            int field=tag>>>3;
            if(type==0) fields.put(field,readVar(in));
            else if(type==2) {
                int length=(int)readVar(in);
                if(length<0 || length>in.available()) throw new IOException("Pesan rusak");
                fields.put(field,in.readNBytes(length));
            } else if(type==1 || type==5) {
                int length=type==1 ? 8:4;
                if(in.skip(length)!=length) throw new EOFException();
            } else throw new IOException("Format pesan tidak didukung");
        }
        return fields;
    }
    static Map<Integer,Object> child(Map<Integer,Object> fields,int field) throws IOException {
        Object value=fields.get(field);
        return value instanceof byte[] ? parse((byte[])value):new HashMap<>();
    }
    static int integer(Map<Integer,Object> fields,int field) {
        Object value=fields.get(field);
        return value instanceof Long ? ((Long)value).intValue():0;
    }
}
