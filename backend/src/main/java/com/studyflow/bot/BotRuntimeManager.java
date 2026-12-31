package com.studyflow.bot;

import com.studyflow.bot.BotDtos.Status;
import com.studyflow.common.ApiException;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

@Service
public class BotRuntimeManager {
  private final BotRepository repo; private final BotEndpointPolicy endpoints; private final ConcurrentHashMap<String,String> running=new ConcurrentHashMap<>();
  private final QqOfficialGatewayManager qqGateways;
  public BotRuntimeManager(BotRepository repo, BotEndpointPolicy endpoints, QqOfficialGatewayManager qqGateways){this.repo=repo;this.endpoints=endpoints;this.qqGateways=qqGateways;}
  private final Object[] locks=java.util.stream.IntStream.range(0,64).mapToObj(i->new Object()).toArray();
  Object lock(String id){return locks[Math.floorMod(id.hashCode(),locks.length)];}
  public java.util.List<BotDtos.BotView> list(long user){return repo.list(user).stream().map(b->live(user,b)).toList();}
  public BotDtos.BotView live(long user,BotDtos.BotView bot){
    String reason="机器人已停止，请启动机器人";
    boolean enabled="RUNNING".equals(bot.desiredState());
    if("qq-official".equals(bot.protocol())) {
      var state=qqGateways.health(user,bot.id());
      if(enabled && state!=null) return bot.live(state.online()?"running":"error",state.started(),state.heartbeat(),state.reason());
      if(enabled) reason="QQ 网关未连接，请重新启动机器人";
      if("error".equals(bot.status())) reason=repo.gatewayFailure(bot.id(),reason);
    } else if(enabled && running.containsKey(bot.id())) return bot;
    else if(enabled) reason="运行实例不存在，请重新启动机器人";
    String status=enabled?"error":"running".equals(bot.status())?"stopped":bot.status();
    return bot.live(status,bot.startedAt(),bot.lastHeartbeatAt(),reason);
  }
  public Status start(long user,String id, Consumer<QqOfficialGatewayManager.Event> eventHandler){
    synchronized(lock(id)){return startLocked(user,id,eventHandler);}
  }
  private Status startLocked(long user,String id, Consumer<QqOfficialGatewayManager.Event> eventHandler){
    BotDtos.BotView bot=repo.get(user,id);
    if(!"qq-official".equals(bot.protocol())&&running.containsKey(id))return new Status("RUNNING","RUNNING","机器人已经在运行",bot.startedAt(),bot.lastHeartbeatAt());
    var c=repo.connection(user,id);
    if("qq-official".equals(bot.protocol())){
      var current=qqGateways.health(user,id);
      if(current!=null){
        if(!current.online())throw new ApiException(409,"BOT_GATEWAY_CONNECTING",current.reason());
        return new Status("RUNNING","RUNNING","机器人已经在运行",current.started(),current.heartbeat());
      }
      repo.status(id,"RUNNING","STARTING");
      try{qqGateways.start(id,user,c.environment(),eventHandler);}
      catch(ApiException e){repo.disconnected(id);repo.authStatus(id,"FAILED",e.code(),e.getMessage());repo.log(id,"ERROR","GATEWAY_CONNECT_FAILED",e.getMessage());throw e;}
      var state=qqGateways.health(user,id);
      if(state==null || !state.online())throw new ApiException(409,"BOT_GATEWAY_NOT_READY","QQ 网关尚未就绪");
      repo.authStatus(id,"AUTHENTICATED",null,null);repo.log(id,"INFO","BOT_STARTED","QQ 官方 WebSocket 长连接已启动");
      return new Status("RUNNING","RUNNING","机器人已启动",state.started(),state.heartbeat());
    }
    if(!"onebot11".equals(bot.protocol()))throw new ApiException(400,"BOT_PROTOCOL_UNSUPPORTED","不支持的机器人协议");
    if(c.endpoint()==null||c.endpoint().isBlank()){repo.status(id,"STOPPED","UNCONFIGURED");throw ApiException.invalid("请先配置 OneBot HTTP API 地址");}
    test(user,id,c.endpoint(),repo.secret(id,"access_token_encrypted"));running.put(id,c.endpoint());repo.status(id,"RUNNING","RUNNING");repo.heartbeat(id);repo.log(id,"INFO","BOT_STARTED","OneBot HTTP 连接测试成功，运行实例已登记");
    return new Status("RUNNING","RUNNING","机器人已启动",repo.get(user,id).startedAt(),repo.get(user,id).lastHeartbeatAt());
  }
  public Status stop(long user,String id){synchronized(lock(id)){BotDtos.BotView bot=repo.get(user,id);qqGateways.stop(id);running.remove(id);repo.status(id,"STOPPED","STOPPED");repo.log(id,"INFO","BOT_STOPPED","机器人已停止");return new Status("STOPPED","STOPPED","机器人已停止",bot.startedAt(),bot.lastHeartbeatAt());}}
  public Status test(long user,String id,String endpoint,String token){URI base=endpoints.validate(endpoint);String path=base.getPath()==null?"":base.getPath().replaceAll("/+$","");URI statusUri=URI.create(base.getScheme()+"://"+base.getRawAuthority()+path+"/get_status");try{var builder=HttpRequest.newBuilder(statusUri).timeout(Duration.ofSeconds(10)).GET();if(token!=null&&!token.isBlank())builder.header("Authorization","Bearer "+token);long start=System.currentTimeMillis();var response=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build().send(builder.build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200||response.statusCode()>=300)throw new ApiException(502,"BOT_UPSTREAM_ERROR","OneBot 返回 HTTP "+response.statusCode());repo.log(id,"INFO","CONNECTION_ESTABLISHED","OneBot get_status 响应成功，耗时 "+(System.currentTimeMillis()-start)+"ms");return new Status("STOPPED","STOPPED","OneBot 连接测试成功",null,null);}catch(ApiException e){repo.log(id,"ERROR","CONNECTION_LOST",e.getMessage());throw e;}catch(Exception e){repo.log(id,"ERROR","CONNECTION_LOST","OneBot 连接失败");throw new ApiException(502,"BOT_CONNECTION_FAILED","OneBot 连接失败，请检查地址和令牌");}}
}
