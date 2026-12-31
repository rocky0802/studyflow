package com.studyflow;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.*;

/** Loopback-only TLS SMTP receiver. No forwarding or external credentials. */
final class LocalSmtp implements AutoCloseable {
  final List<MimeMessage> messages=new CopyOnWriteArrayList<>();
  private final SSLContext previous=SSLContext.getDefault();
  private final ServerSocket server;
  private final Thread worker;
  private volatile Exception failure;

  LocalSmtp(Path dir) throws Exception {
    var file=dir.resolve("test.p12");String password="fixture-only";
    var keytool=Path.of(System.getProperty("java.home"),"bin",File.separatorChar=='\\'?"keytool.exe":"keytool");
    var process=new ProcessBuilder(keytool.toString(),"-genkeypair","-alias","smtp","-keystore",file.toString(),
        "-storetype","PKCS12","-storepass",password,"-keyalg","RSA","-validity","1","-dname","CN=localhost","-ext","SAN=ip:127.0.0.1")
        .redirectErrorStream(true).start();
    byte[] log=process.getInputStream().readAllBytes();
    if(process.waitFor()!=0)throw new IOException(new String(log,StandardCharsets.UTF_8));
    var keys=KeyStore.getInstance(file.toFile(),password.toCharArray());
    var km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,password.toCharArray());
    var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
    var tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),null);
    server=tls.getServerSocketFactory().createServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
    worker=new Thread(this::listen,"test-smtp");worker.setDaemon(true);worker.start();SSLContext.setDefault(tls);
  }
  int port(){return server.getLocalPort();}
  private void listen(){
    while(!server.isClosed())try(var socket=server.accept()){
      socket.setSoTimeout(10000);
      var in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.ISO_8859_1));
      var out=new PrintWriter(socket.getOutputStream(),true,StandardCharsets.US_ASCII);
      out.print("220 localhost ready\r\n");out.flush();
      for(String line;(line=in.readLine())!=null;){
        if(line.startsWith("EHLO"))out.print("250-localhost\r\n250 AUTH PLAIN\r\n");
        else if(line.startsWith("AUTH PLAIN "))out.print("235 authenticated\r\n");
        else if(line.startsWith("MAIL FROM:")||line.startsWith("RCPT TO:"))out.print("250 OK\r\n");
        else if(line.equals("DATA")){
          out.print("354 send message\r\n");out.flush();var data=new ByteArrayOutputStream();
          while(true){
            String part=in.readLine();if(part==null)throw new EOFException();if(part.equals("."))break;
            data.write(((part.startsWith("..")?part.substring(1):part)+"\r\n").getBytes(StandardCharsets.ISO_8859_1));
          }
          messages.add(new MimeMessage(Session.getInstance(new Properties()),new ByteArrayInputStream(data.toByteArray())));
          out.print("250 accepted\r\n");
        }else if(line.equals("QUIT")){out.print("221 bye\r\n");out.flush();break;}
        else out.print("502 unsupported\r\n");
        out.flush();
      }
    }catch(Exception e){if(!server.isClosed())failure=e;return;}
  }
  public void close() throws Exception {
    SSLContext.setDefault(previous);server.close();worker.join(2000);if(failure!=null)throw failure;
  }
}
