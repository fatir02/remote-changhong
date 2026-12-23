package id.pribadi.tv;
final class SocketCloser {
 static void close(java.net.Socket socket){
  if(socket==null)return;
  Runnable close=()->{try{socket.close();}catch(java.io.IOException ignored){}};
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())new Thread(close,"TV disconnect").start();
  else close.run();
 }
}
