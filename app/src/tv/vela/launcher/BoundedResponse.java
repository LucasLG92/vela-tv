package tv.vela.launcher;

import java.io.*;

final class BoundedResponse {
    private BoundedResponse(){}
    // A caller-owned destination lets large artwork go straight to the temporary cache file.
    static void copy(InputStream in,OutputStream out,int limit,long timeoutNanos,String error)throws IOException{
        byte[] buffer=new byte[8192];
        long start=System.nanoTime();
        int remaining=limit;
        for(;;){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int n=in.read(buffer);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(n<0)return;
            if(n==0||n>remaining||(timeoutNanos>0&&System.nanoTime()-start>timeoutNanos))throw new IOException(error);
            out.write(buffer,0,n);
            remaining-=n;
        }
    }
}
