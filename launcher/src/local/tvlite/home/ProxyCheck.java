package local.tvlite.home;
import java.net.*;
import java.io.*;
import javax.net.ssl.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class ProxyCheck {
    static boolean privateIpv4(String h){try{String[] parts=h.split("\\.",-1);if(parts.length!=4)return false;int[] b=new int[4];for(int i=0;i<4;i++){if(!parts[i].matches("0|[1-9][0-9]{0,2}"))return false;b[i]=Integer.parseInt(parts[i]);if(b[i]>255)return false;}return b[0]==10||b[0]==192&&b[1]==168||b[0]==172&&b[1]>=16&&b[1]<=31;}catch(Exception e){return false;}}
    static String run(String ip,int port){
        StringBuilder out=new StringBuilder();long begin=android.os.SystemClock.elapsedRealtime();String step="TCP 连接";
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(ip,port),5000);socket.setSoTimeout(7000);out.append("✓ 代理端口可达 · ").append(android.os.SystemClock.elapsedRealtime()-begin).append(" ms\n");
            step="SOCKS5 握手";DataInputStream in=new DataInputStream(socket.getInputStream());OutputStream send=socket.getOutputStream();send.write(new byte[]{5,1,0});send.flush();int version=in.readUnsignedByte(),auth=in.readUnsignedByte();if(version!=5||auth!=0)throw new IOException("服务器未接受无认证 SOCKS5");out.append("✓ SOCKS5 无认证握手成功\n");
            step="代理访问 YouTube";String target="www.youtube.com";byte[] name=target.getBytes(StandardCharsets.US_ASCII);ByteArrayOutputStream req=new ByteArrayOutputStream();req.write(new byte[]{5,1,0,3,(byte)name.length});req.write(name);req.write(new byte[]{1,(byte)187});send.write(req.toByteArray());send.flush();if(in.readUnsignedByte()!=5)throw new IOException("响应协议错误");int code=in.readUnsignedByte();if(code!=0)throw new IOException("SOCKS5 拒绝连接："+code);in.readUnsignedByte();int type=in.readUnsignedByte();int n=type==1?4:type==4?16:type==3?in.readUnsignedByte():-1;if(n<0)throw new IOException("地址格式错误");byte[] discard=new byte[n+2];in.readFully(discard);
            out.append("✓ 代理已建立到 YouTube 的连接\n");step="TLS / HTTPS 验证";
            SSLSocketFactory factory=(SSLSocketFactory)SSLSocketFactory.getDefault();try(SSLSocket tls=(SSLSocket)factory.createSocket(socket,target,443,true)){
                tls.setSoTimeout(7000);SSLParameters params=tls.getSSLParameters();params.setEndpointIdentificationAlgorithm("HTTPS");params.setServerNames(java.util.Collections.singletonList(new SNIHostName(target)));tls.setSSLParameters(params);tls.startHandshake();
                tls.getOutputStream().write(("GET /generate_204 HTTP/1.1\r\nHost: "+target+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));tls.getOutputStream().flush();BufferedReader reader=new BufferedReader(new InputStreamReader(tls.getInputStream(),StandardCharsets.US_ASCII));String line=reader.readLine();if(line==null||!line.matches("HTTP/1\\.[01] [0-9]{3}.*"))throw new IOException("未收到 HTTP 响应");int status=Integer.parseInt(line.substring(9,12));out.append(status>=200&&status<400?"✓ ":"⚠ ").append("YouTube HTTPS 返回 HTTP ").append(status).append(" · ").append(android.os.SystemClock.elapsedRealtime()-begin).append(" ms\n");
            }out.append("此检查不等于 SmartTube 实际视频播放验收。");
        }catch(Exception e){out.append("✗ ").append(step).append("失败 · ").append(e.getClass().getSimpleName());if(e instanceof IOException&&e.getMessage()!=null)out.append("：").append(e.getMessage());}
        return out.toString();
    }
}
