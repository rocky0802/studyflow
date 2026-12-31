package com.studyflow.agent;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient.*;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.Supplier;

@Component
public class ToolRegistry {
  enum Risk { READ, CREATE, CHANGE, DELETE }
  // Only explicit display metadata may enter step history, never the tool response itself.
  record Result(Object data,String summary,String resourceId,Map<String,Object> card) {
    Result(Object data,String summary,String resourceId){this(data,summary,resourceId,Map.of());}
  }
  record Plan(Map<String,Object> preview,Supplier<Result> execute,java.util.function.BooleanSupplier authorize) {
    Plan(Map<String,Object> preview,Supplier<Result> execute){this(preview,execute,()->false);}
  }
  interface Handler { Plan prepare(GenerationTask task,JsonNode args); }
  record Tool(String module,Definition definition,Risk risk,Handler handler) {
    boolean confirm(){return risk!=Risk.READ;}
    int timeoutSeconds(){return module.equals("mail")||module.equals("knowledge")?90:30;}
  }
  private final Map<String,Tool> tools=new LinkedHashMap<>();
  private final ObjectReader reader;
  private final BusinessTools business;
  ToolRegistry(ObjectMapper json,BusinessTools business,MailTools mail,ScheduleTools schedule){
    this.business=business;
    reader=json.reader().with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    business.register(this); mail.register(this); schedule.register(this);
  }
  static Plan read(Supplier<Object> query,String summary){return new Plan(Map.of(),()->new Result(query.get(),summary,null));}
  static Result saved(String id,String summary){return new Result(Map.of("id",id,"result",summary),summary,id);}
  static String text(JsonNode a,String field){return a.path(field).asText("");}
  static List<String> strings(JsonNode array){var list=new ArrayList<String>();array.forEach(n->list.add(n.textValue()));return List.copyOf(list);}
  static String clip(String s,int max){return s==null?"":s.length()<=max?s:s.substring(0,max)+"…";}
  static Map<String,Object> only(Map<?,?> item,String... fields){
    var result=new LinkedHashMap<String,Object>();
    for(String key:fields)if(item.get(key)!=null)result.put(key,item.get(key));
    return result;
  }
  // One field specification drives both the advertised schema and server-side checks.
  void add(String module,String name,String description,Risk risk,String spec,Handler handler){
    var fields=new LinkedHashMap<String,Object>();var required=new ArrayList<String>();
    for(String field:spec.split(" ")){
      if(field.isBlank())continue;
      String[] parts=field.split(":");String key=parts[0].replace("?","");
      if(!parts[0].endsWith("?"))required.add(key);
      String type=parts.length>1?parts[1]:"64";
      fields.put(key,switch(type){
        case "array" -> Map.of("type","array","minItems",1,"maxItems",12,"items",Map.of("type","string","minLength",1,"maxLength",254));
        case "bool" -> Map.of("type","boolean");
        case "int" -> Map.of("type","integer","minimum",1,"maximum",365);
        default -> type.contains("|")?Map.of("type","string","enum",List.of(type.split("\\|"))):Map.of("type","string","minLength",1,"maxLength",Integer.parseInt(type));
      });
    }
    var def=new Definition(name,description,Map.of("type","object","properties",fields,"required",required,"additionalProperties",false));
    if(tools.putIfAbsent(name,new Tool(module,def,risk,handler))!=null)throw new IllegalStateException(name);
  }
  BusinessTools.QqChoice directQq(GenerationTask task){return business.directQq(task);}
  Map<String,Tool> available(GenerationTask task,String selected){
    var modules=new LinkedHashSet<String>();var result=new LinkedHashMap<String,Tool>();
    var enabled=new HashMap<String,Boolean>();
    for(var tool:tools.values()){
      if(!enabled.computeIfAbsent(tool.module,m->business.enabled(task,m)))continue;
      modules.add(tool.module);
      if(tool.module.equals(selected)&&(!tool.definition.name().equals("send_qq_message")||business.canSendQq(task)))
        result.put(tool.definition.name(),tool);
    }
    var def=new Definition("select_tools","选取或切换业务模块，下一轮使用其工具。workspace 是学习工作台，schedule 是后台定时任务、提醒和自动保存或发送学习周报。",
        Map.of("type","object","properties",Map.of("module",Map.of("type","string","enum",List.copyOf(modules))),"required",List.of("module"),"additionalProperties",false));
    result.put(def.name(),new Tool("directory",def,Risk.READ,(t,a)->read(()->text(a,"module"),"已选择业务模块")));
    return result;
  }
  JsonNode structured(String raw){
    try{
      JsonNode n=reader.readTree(raw);
      if(n!=null&&n.isObject()){
        if(n.size()==2&&"final".equals(text(n,"operation"))&&n.path("answer").isTextual()&&!text(n,"answer").isBlank())return n;
        if(n.size()==5&&"call".equals(text(n,"operation"))&&n.path("tool").isTextual()&&n.path("arguments").isObject()
            &&n.path("description").isTextual()&&!text(n,"description").isBlank()&&text(n,"description").length()<=300
            &&n.path("preconditions").isArray()&&n.path("preconditions").isEmpty())return n;
      }
    }catch(java.io.IOException ignored){}
    throw ApiException.invalid("模型输出不兼容受限 JSON 任务格式或前置条件未满足，未执行该操作");
  }
  JsonNode validate(Tool tool,String raw){
    JsonNode args;
    try{args=reader.readTree(raw);}catch(Exception ex){throw ApiException.invalid("工具参数不是合法 JSON");}
    if(args==null||!args.isObject())throw ApiException.invalid("工具参数应为对象");
    Map<?,?> props=(Map<?,?>)tool.definition.parameters().get("properties");
    for(Object key:(List<?>)tool.definition.parameters().get("required"))if(!args.has(key.toString()))throw ApiException.invalid("缺少参数："+key);
    args.fields().forEachRemaining(entry->{
      if(!(props.get(entry.getKey()) instanceof Map<?,?> rule)||!valid(entry.getValue(),rule))throw ApiException.invalid("工具参数类型、长度或取值不正确");
    });
    return args;
  }
  private boolean valid(JsonNode value,Map<?,?> rule){
    return switch(rule.get("type").toString()){
      case "array" -> value.isArray()&&value.size()>0&&value.size()<=(int)rule.get("maxItems")&&
          java.util.stream.StreamSupport.stream(value.spliterator(),false).allMatch(n->valid(n,(Map<?,?>)rule.get("items")));
      case "boolean" -> value.isBoolean();
      case "integer" -> value.isIntegralNumber()&&value.canConvertToInt()&&value.intValue()>=1&&value.intValue()<=(int)rule.get("maximum");
      default -> value.isTextual()&&!value.asText().isBlank()&&value.asText().indexOf('\0')<0&&
          (rule.containsKey("enum")?((List<?>)rule.get("enum")).contains(value.asText()):value.asText().length()<=(int)rule.get("maxLength"));
    };
  }
}
