package com.studyflow;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Tests wire contracts, not semantic ranking. Deliberately includes stale and out-of-scope point IDs. */
final class VectorProtocolFixture implements HttpHandler {
  private final ObjectMapper json=new ObjectMapper();
  final List<JsonNode> queries=new CopyOnWriteArrayList<>(), batches=new CopyOnWriteArrayList<>(), deletes=new CopyOnWriteArrayList<>();
  final Set<String> collections=ConcurrentHashMap.newKeySet();
  private final List<String> points=new CopyOnWriteArrayList<>();
  final Map<String,JsonNode> payloads=new ConcurrentHashMap<>();
  volatile boolean down,noHits,authDenied;
  void reset(){ down=false;noHits=false;authDenied=false;points.clear();payloads.clear();collections.clear();queries.clear();batches.clear();deletes.clear(); }
  public void handle(HttpExchange exchange) throws IOException {
    try(exchange) {
      String path=exchange.getRequestURI().getPath();
      JsonNode body=json.readTree(exchange.getRequestBody());
      if(path.startsWith("/v1/")) {
        boolean embed=path.endsWith("embeddings");var rows=new ArrayList<Object>();
        var input=body.path(embed?"input":"documents");if(embed)batches.add(input);
        for(int i=input.size()-1;i>=0;i--) rows.add(embed?Map.of("index",i,"embedding",List.of(1,2,3)):Map.of("index",i,"relevance_score",i*0.1));
        respond(exchange,Map.of(embed?"data":"results",rows));return;
      }
      if(authDenied || !"fixture-only".equals(exchange.getRequestHeaders().getFirst("api-key"))) {exchange.sendResponseHeaders(403,-1);return;}
      if(down) {exchange.sendResponseHeaders(503,-1);return;}
      Object result=Map.of("status","completed");
      if(path.equals("/collections")) result=Map.of("collections",List.of());
      else if(path.endsWith("/query")) {
        queries.add(body);result=Map.of("points",noHits?List.of():points.stream().map(id->Map.of("id",id,"score",0.8)).toList());
      } else if(path.endsWith("/count")) {
        var conditions=body.at("/filter/must");
        if(!body.path("exact").asBoolean() || conditions.size()!=4) {exchange.sendResponseHeaders(400,-1);return;}
        result=Map.of("count",payloads.values().stream().filter(p->{
          for(var c:conditions) if(!p.path(c.path("key").asText()).equals(c.at("/match/value"))) return false;
          return true;
        }).count());
      } else if(path.endsWith("/delete")) deletes.add(body);
      else if(path.endsWith("/points")) {
        for(var point:body.path("points")) {
          var payload=point.path("payload");
          if(!"wait=true".equals(exchange.getRequestURI().getQuery()) || payload.path("user_id").asInt()!=1 ||
              !point.path("id").equals(payload.path("chunk_id")) || !payload.has("index_version") || payload.has("content")) {
            exchange.sendResponseHeaders(400,-1);return;
          }
          points.add(point.path("id").asText());
          payloads.put(point.path("id").asText(),payload);
        }
      } else if(exchange.getRequestMethod().equals("PUT")) {
        if(body.at("/vectors/size").asInt()!=3){exchange.sendResponseHeaders(400,-1);return;}
        collections.add(path);result=true;
      } else if(!collections.contains(path)) { exchange.sendResponseHeaders(404,-1);return; }
      else result=Map.of("config",Map.of("params",Map.of("vectors",Map.of("size",3,"distance","Cosine"))));
      respond(exchange,Map.of("status","ok","result",result));
    }
  }
  private void respond(HttpExchange exchange,Object data) throws IOException {
    byte[] bytes=json.writeValueAsBytes(data);exchange.getResponseHeaders().set("Content-Type","application/json");
    exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);
  }
}
