package com.studyflow.model.service;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.logging.Trace;
import com.studyflow.model.adapter.ReasoningParameters;
import com.studyflow.model.client.*;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.entity.*;
import com.studyflow.model.entity.ReasoningReport.Step;
import com.studyflow.model.repository.ModelRepository;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Service;

@Service
public class ReasoningProbeService {
  private static final String QUESTION="How many integers from 1 to 1000 are divisible by exactly two of 3, 5 and 7? Reply with the integer only.";
  private record Key(long user,String id) {}
  private final ConcurrentMap<Key,Job> jobs=new ConcurrentHashMap<>();
  private final ExecutorService workers=Executors.newFixedThreadPool(3);
  private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
  private final ModelService models;
  private final ModelRepository repo;
  public ReasoningProbeService(ModelService models,ModelRepository repo){this.models=models;this.repo=repo;}

  public synchronized ReasoningReport start(long user,String id){
    var key=new Key(user,id);
    var snapshot=repo.probe(user,id);
    var running=jobs.get(key);
    if(running!=null){
      if(running.revision==snapshot.revision())return running.view;
      running.stop();
      throw new ApiException(409,"TEST_CHANGED","配置已更新，正在停止旧测试，请稍后重试");
    }
    if(jobs.size()>=3)throw new ApiException(429,"TEST_LIMIT","同时最多执行三个思考能力测试");
    var model=models.available(user,id);
    var job=new Job(key,snapshot,model,models.chatProvider(user,model));
    jobs.put(key,job);
    workers.execute(Trace.wrap(job));
    return job.view;
  }
  public ReasoningReport get(long user,String id){
    var job=jobs.get(new Key(user,id));
    var snapshot=repo.probe(user,id);
    return job!=null && job.revision==snapshot.revision()?job.view:snapshot.report();
  }
  public ReasoningReport cancel(long user,String id){
    var job=jobs.get(new Key(user,id));
    var snapshot=repo.probe(user,id);
    if(job==null || job.revision!=snapshot.revision())return snapshot.report();
    job.stop();return job.view;
  }
  @PreDestroy void close(){jobs.values().forEach(Job::stop);workers.shutdownNow();timer.shutdownNow();}

  private final class Job implements Runnable {
    final Key key;
    final long revision,startedAt=System.currentTimeMillis(),start=System.nanoTime(),deadline;
    final AiModel model;
    final AiProvider provider;
    final String mapping;
    final CountDownLatch stopped=new CountDownLatch(1);
    final List<Step> steps=new ArrayList<>();
    final Map<String,Boolean> decisions=new HashMap<>();
    volatile ReasoningReport view;
    ReasoningReport terminal;
    volatile CallControl control;

    Job(Key key,ModelRepository.ProbeSnapshot snapshot,AiModel model,AiProvider provider){
      this.key=key;this.revision=snapshot.revision();this.model=model;this.provider=provider;
      mapping=Objects.requireNonNullElse(model.chatRouting().reasoningParameter(),
          "openai-responses".equals(provider.endpointType())?"RESPONSES_REASONING_EFFORT":"CHAT_REASONING_EFFORT");
      if(snapshot.report()!=null && mapping.equals(snapshot.report().mapping()))decisions.putAll(snapshot.report().decisions());
      deadline=start+TimeUnit.MILLISECONDS.toNanos(provider.requestSettings().testTotalTimeoutMs());
      publish("RUNNING","baseline",0,null);
    }
    void stop(){stopped.countDown();var call=control;if(call!=null)call.cancel();}
    void publish(String status,String current,int retries,String error){
      var report=new ReasoningReport(model.modelId(),provider.endpointType(),mapping,startedAt,elapsed(start),status,current,
          retries,List.copyOf(steps),error,Map.copyOf(decisions));
      // Readers must not see a completed probe before the model list can read its decisions.
      if("RUNNING".equals(status))view=report;else terminal=report;
    }
    long remaining(){
      if(stopped.getCount()==0)throw new CancellationException();
      long left=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
      if(left<=0)throw new TimeoutExceptionWrapper();
      return left;
    }
    @Override public void run(){
      try {
        try {
          var base=measure(null,false);
          if(!base.accepted())publish("FAILED",null,0,base.error());
          else {
            String streamLevel=null;
            for(String level:List.of("none","low","medium","high","xhigh")){
              if("medium".equals(level)&&"DEEPSEEK_THINKING".equals(mapping))continue;
              var step=measure(level,false);
              if(step.accepted()&&!"none".equals(level)&&streamLevel==null)streamLevel=level;
              if(step.httpStatus()!=null&&Set.of(401,403,404,429).contains(step.httpStatus())){
                publish("FAILED",null,0,step.error());break;
              }
            }
            if(terminal==null){
              if(streamLevel!=null)measure(streamLevel,true);
              publish("COMPLETED",null,0,null);
            }
          }
        }catch(CancellationException e){publish("CANCELLED",null,0,"测试已取消");}
        catch(TimeoutExceptionWrapper e){publish("FAILED",null,0,"超过测试总时限，请调整高级请求配置");}
        catch(RuntimeException e){Events.warn("model","reasoning_probe_failed",e,"providerId",provider.id());publish("FAILED",null,0,"测试异常中断");}
        synchronized(ReasoningProbeService.this){
          if(!repo.saveProbe(key.user(),key.id(),revision,terminal))
            Events.info("model","reasoning_probe_obsolete","providerId",provider.id(),"model",model.modelId());
          jobs.remove(key,this);
        }
      }finally{jobs.remove(key,this);}
    }
    Step measure(String level,boolean stream){
      long begin=System.nanoTime();
      var settings=provider.requestSettings();
      var input=new ChatInput(model.modelId(),List.of(new Turn("user",QUESTION)),null,null,
          Math.min(1024,Objects.requireNonNullElse(model.maxOutputTokens(),1024)),List.of(),level,level!=null && model.routing().reasoningSummary(),mapping);
      var parameters=ReasoningParameters.of(input,provider.endpointType());
      if(level!=null && parameters.isEmpty())throw ApiException.invalid("测试协议与推理参数映射不匹配");
      int retries=0;
      while(true){
        if(repo.probe(key.user(),key.id()).revision()!=revision)throw new CancellationException();
        publish("RUNNING",stream?"stream:"+level:Objects.requireNonNullElse(level,"baseline"),retries,null);
        var call=new CallControl().metadata(model.modelId(),level);control=call;
        int timeout=(int)Math.min(remaining(),level==null?settings.testTimeoutMs():settings.reasoningFirstTokenTimeoutMs());
        var target=provider.route(provider.endpointType(),timeout,provider.endpointOverride());
        var observation=new Observation(begin);
        ScheduledFuture<?> expiry=timer.schedule(call::expire,timeout,TimeUnit.MILLISECONDS);
        String result,error=null,code=null;
        try {
          if(stream)models.client(provider).streamChat(target,input,call,observation::receive);
          else {
            var out=models.client(provider).chat(target,input,call);
            observation.text=present(out.content());observation.summary=present(out.reasoning());observation.usage=out.usage();
            out.checkComplete();
          }
          call.check();
          if(!observation.text)throw new UpstreamException(null,"EMPTY_MODEL_OUTPUT","上游未返回有效文本");
          boolean evidence=observation.summary||observation.usage!=null&&Objects.requireNonNullElse(observation.usage.reasoningTokens(),0)>0;
          result=evidence?"EVIDENCE":"ACCEPTED";
        }catch(ApiException e){
          if(!observation.text&&!observation.summary&&ModelService.retryable(e)&&retries<settings.testMaxRetries()){
            long wait=Math.min(remaining(),ModelService.backoff(settings,retries++));
            publish("RUNNING",view.current(),retries,null);
            try{stopped.await(wait,TimeUnit.MILLISECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new CancellationException();}
            continue;
          }
          code=e.code();result="REASONING_REJECTED".equals(code)?"REJECTED":"FAILED";
          error="TIMEOUT".equals(e.code())?"模型测试超时":e.getMessage();
        }finally{expiry.cancel(false);}
        if(stopped.getCount()==0)throw new CancellationException();
        var step=new Step(level,stream,parameters,call.httpStatus(),observation.first,elapsed(begin),observation.usage,observation.summary,retries,result,error);
        steps.add(step);
        if(level!=null&&(step.accepted()||"REJECTED".equals(result)))decisions.put(level,step.accepted());
        Events.info("model","reasoning_probe_step","providerId",provider.id(),"model",model.modelId(),"protocol",provider.endpointType(),
            "effort",level,"sentEffort",ReasoningParameters.logValue(parameters),"status",call.httpStatus(),"result",result,"ms",step.elapsedMs(),"retries",retries,"code",code,"stream",stream);
        return step;
      }
    }
  }
  private static class TimeoutExceptionWrapper extends RuntimeException {}
  private static long elapsed(long start){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);}
  private static boolean present(String text){return text!=null&&!text.isBlank();}
  private static final class Observation {
    final long start;
    boolean text,summary;
    Long first;
    Usage usage;
    Observation(long start){this.start=start;}
    void receive(Chunk chunk){
      if(chunk.usage()!=null)usage=chunk.usage();
      if(present(chunk.content())){text=true;if(first==null)first=elapsed(start);}
      summary|=present(chunk.reasoning());
    }
  }
}
