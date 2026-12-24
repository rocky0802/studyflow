package com.studyflow.bot;

import com.studyflow.bot.BotDtos.Status;
import com.studyflow.common.ApiException;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class BotRuntimeManager {
  private final BotRepository repo; private final BotEndpointPolicy endpoints; private final ConcurrentHashMap<String,String> running=new ConcurrentHashMap<>();
  public BotRuntimeManager(BotRepository repo, BotEndpointPolicy endpoints){this.repo=repo;this.endpoints=endpoints;}
  public Status start(long user,String id){BotDtos.BotView bot=repo.get(user,id); if(running.containsKey(id))return new Status("RUNNING","RUNNING","机器人已经在运行",bot.startedAt(),bot.lastHeartbeatAt()); if(!"ONEBOT_11".equals(bot.protocol())){repo.status(id,"RUNNING","ERROR");repo.log(id,"ERROR","AUTH_ERROR","QQ 官方机器人适配器尚未配置");throw new ApiException(501,"QQ_OFFICIAL_ADAPTER_UNAVAILABLE","QQ 官方机器人回调适配器尚未配置");} var c=repo.connection(user,id); if(c.endpoint()==null||c.endpoint().isBlank()){repo.status(id,"STOPPED","UNCONFIGURED");throw ApiException.invalid("请先配置 OneBot 连接地址");} test(user,id,c.endpoint(),repo.secret(id,"access_token_encrypted")); running.put(id,c.endpoint());repo.status(id,"RUNNING","RUNNING");repo.heartbeat(id);repo.log(id,"INFO","BOT_STARTED","OneBot HTTP 连接测试成功，运行实例已登记");return new Status("RUNNING","RUNNING","机器人已启动",repo.get(user,id).startedAt(),repo.get(user,id).lastHeartbeatAt());}
  public Status stop(long user,String id){BotDtos.BotView bot=repo.get(user,id);running.remove(id);repo.status(id,"STOPPED","STOPPED");repo.log(id,"INFO","BOT_STOPPED","机器人已停止");return new Status("STOPPED","STOPPED","机器人已停止",bot.startedAt(),bot.lastHeartbeatAt());}
  public Status test(long user,String id,String endpoint,String token){URI base=endpoints.validate(endpoint);String path=base.getPath()==null?"":base.getPath().replaceAll("/+$","");URI statusUri=URI.create(base.getScheme()+"://"+base.getRawAuthority()+path+"/get_status");try{var builder=HttpRequest.newBuilder(statusUri).timeout(Duration.ofSeconds(10)).GET();if(token!=null&&!token.isBlank())builder.header("Authorization","Bearer "+token);long start=System.currentTimeMillis();var response=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build().send(builder.build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200||response.statusCode()>=300)throw new ApiException(502,"BOT_UPSTREAM_ERROR","OneBot 返回 HTTP "+response.statusCode());repo.log(id,"INFO","CONNECTION_ESTABLISHED","OneBot get_status 响应成功，耗时 "+(System.currentTimeMillis()-start)+"ms");return new Status("STOPPED","STOPPED","OneBot 连接测试成功",null,null);}catch(ApiException e){repo.log(id,"ERROR","CONNECTION_LOST",e.getMessage());throw e;}catch(Exception e){repo.log(id,"ERROR","CONNECTION_LOST","OneBot 连接失败");throw new ApiException(502,"BOT_CONNECTION_FAILED","OneBot 连接失败，请检查地址和令牌");}}
}
