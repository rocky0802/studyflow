package com.studyflow.bot;
import com.studyflow.logging.*;

import com.studyflow.notification.event.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.net.URI;
import com.studyflow.common.LazyHttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

@Service
public class QqOfficialGatewayManager {
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher publisher;
  public record Event(String id, String type, JsonNode data) {}

  private final BotRepository repo;
  private final QqOfficialBotService official;
  private final ObjectMapper json;
  private final LazyHttpClient http = new LazyHttpClient(Duration.ofSeconds(10));
  private final ExecutorService connections = Executors.newCachedThreadPool(runnable -> {
    Thread thread = new Thread(runnable, "qq-bot-gateway-connect");
    thread.setDaemon(true);
    return thread;
  });
  private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, runnable -> {
    Thread thread = new Thread(runnable, "qq-bot-gateway-timer");
    thread.setDaemon(true);
    return thread;
  });
  private final ConcurrentHashMap<String, GatewayConnection> active = new ConcurrentHashMap<>();

  public QqOfficialGatewayManager(BotRepository repo, QqOfficialBotService official, ObjectMapper json) {
    this.repo = repo;
    this.official = official;
    this.json = json;
  }

  public record Health(boolean online, Instant started, Instant heartbeat, String reason) {}

  public Health health(long user, String botId) {
    var c = active.get(botId);
    if (c == null || c.userId != user || c.stopped.get()) return null;
    WebSocket socket = c.socket;
    Instant started = c.readyAt, ack = c.ackAt;
    if (started == null || socket == null || socket.isInputClosed() || socket.isOutputClosed())
      return new Health(false,null,null,c.readyOnce.get()?"QQ 网关连接中断，正在重连":"QQ 网关正在连接，尚未就绪");
    boolean fresh = fresh(ack == null ? started : ack, Instant.now(), c.heartbeatIntervalMs);
    return new Health(fresh,started,ack,fresh?null:"QQ 网关心跳已超时，正在恢复连接");
  }

  static boolean fresh(Instant last, Instant now, long interval) {
    return interval > 0 && !last.isAfter(now) && now.isBefore(last.plusMillis(interval * 2));
  }

  public void start(String botId, long userId, String environment, Consumer<Event> eventHandler) {
    GatewayConnection connection = new GatewayConnection(botId, userId, environment, eventHandler);
    GatewayConnection existing = active.putIfAbsent(botId, connection);
    if (existing != null) {
      var state = health(userId,botId);
      if (state != null && state.online()) return;
      throw new ApiException(409, "BOT_GATEWAY_CONNECTING", "QQ 官方网关正在连接");
    }

    try {
      connection.connect();
      connection.awaitReady();
    } catch (ApiException e) {
      active.remove(botId, connection);
      connection.close();
      throw e;
    } catch (Exception e) {
      active.remove(botId, connection);
      connection.close();
      throw new ApiException(502, "BOT_GATEWAY_CONNECT_FAILED", "QQ 官方网关连接失败，请检查网络和机器人凭证",e);
    }
  }

  public void stop(String botId) {
    GatewayConnection connection = active.remove(botId);
    if (connection != null) connection.close();
  }

  @PreDestroy
  public void shutdown() {
    active.values().forEach(GatewayConnection::close);
    active.clear();
    connections.shutdownNow();
    scheduler.shutdownNow();
  }

  private final class GatewayConnection {
    private final String botId;
    private final long userId;
    private final String environment;
    private final Consumer<Event> eventHandler;
    private final CompletableFuture<Void> initialReady = new CompletableFuture<>();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final AtomicBoolean connecting = new AtomicBoolean();
    private final AtomicBoolean retryScheduled = new AtomicBoolean();
    private final AtomicBoolean readyOnce = new AtomicBoolean();
    private final AtomicBoolean alerted = new AtomicBoolean();
    private int consecutiveRetries;
    private void report(NoticeKind kind) {
      if(kind!=NoticeKind.BOT_UP&&!alerted.compareAndSet(false,true)) return;
      publisher.publishEvent(new Notice(userId,kind,botId,botId+":"+System.currentTimeMillis()/600000));
    }
    private final AtomicBoolean heartbeatAckPending = new AtomicBoolean();
    private final AtomicLong generation = new AtomicLong();
    private final AtomicInteger reconnectAttempt = new AtomicInteger();
    private volatile WebSocket socket;
    private volatile GatewayListener currentListener;
    private volatile Instant readyAt, ackAt;
    private volatile ScheduledFuture<?> heartbeatTask;
    private volatile ScheduledFuture<?> reconnectTask;
    private volatile long heartbeatIntervalMs;
    private volatile long lastSequence = -1;
    private volatile String sessionId;

    private GatewayConnection(String botId, long userId, String environment, Consumer<Event> eventHandler) {
      this.botId = botId;
      this.userId = userId;
      this.environment = environment;
      this.eventHandler = eventHandler;
    }

    private void awaitReady() throws Exception {
      try { initialReady.get(40, TimeUnit.SECONDS); }
      catch (java.util.concurrent.ExecutionException e) {
        if (e.getCause() instanceof ApiException failure) throw failure;
        throw e;
      } catch (java.util.concurrent.TimeoutException e) {
        throw new ApiException(504,"BOT_GATEWAY_TIMEOUT","等待 QQ 网关就绪超时，请检查网络和开放平台事件权限");
      }
    }

    private void connect() {
      if (stopped.get() || !connecting.compareAndSet(false, true)) return;
      long attempt = generation.incrementAndGet();
      connections.execute(Trace.wrap(() -> {
        Trace.bind("botId",botId);Trace.bind("userId",userId);
        var context=Trace.capture();
        try {
          String token = official.tokenFor(botId, userId);
          String gatewayUrl = official.gatewayUrl(token, environment);
          http.get().newWebSocketBuilder()
              .connectTimeout(Duration.ofSeconds(15))
              .buildAsync(URI.create(gatewayUrl), new GatewayListener(attempt, token))
              .whenComplete((webSocket, error) -> {
                if (error != null) {
                  try(var scope=Trace.use(context)){connectionFailed(attempt, error);}
                } else if (stopped.get() || generation.get()!=attempt) {
                  webSocket.abort();
                }
              });
        } catch (Exception e) {
          connectionFailed(attempt, e);
        }
      }));
    }

    private void connectionFailed(long attempt, Throwable error) {
      if (generation.get() != attempt || stopped.get()) return;
      connecting.set(false);
      var failure=asApiException(error);
      Events.warn("bot","gateway_connect_failed",error,"attempt",attempt,"botId",botId);
      if(failure.code().equals("BOT_CREDENTIALS_INVALID")||failure.code().equals("BOT_TOKEN_EXPIRED")) report(NoticeKind.BOT_AUTH);
      if (!readyOnce.get()) {
        initialReady.completeExceptionally(failure);
        return;
      }
      log("WARN", "GATEWAY_RECONNECT", "QQ 官方网关连接中断，正在自动重连");
      scheduleReconnect(-1, 0);
    }

    private ApiException asApiException(Throwable error) {
      Throwable cause = error;
      while (!(cause instanceof ApiException) && cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
      if (cause instanceof ApiException apiException) return apiException;
      if (cause instanceof java.net.http.HttpTimeoutException)
        return new ApiException(504, "BOT_GATEWAY_TIMEOUT", "连接 QQ 官方网关超时",error);
      return new ApiException(502, "BOT_GATEWAY_CONNECT_FAILED", "QQ 官方网关连接失败，请检查网络和机器人凭证",error);
    }

    private void handlePacket(long attempt, GatewayListener listener, String text) {
      if (generation.get() != attempt || stopped.get() || listener.terminalHandled.get()) return;
      try {
        JsonNode packet = json.readTree(text);
        if (packet.hasNonNull("s")) lastSequence = packet.path("s").asLong(lastSequence);
        int op = packet.path("op").asInt(-1);
        switch (op) {
          case 0 -> handleDispatch(packet);
          case 1 -> sendHeartbeat(attempt);
          case 7 -> requestReconnect(listener, 500);
          case 9 -> handleInvalidSession(packet, listener);
          case 10 -> handleHello(attempt, listener, packet);
          case 11 -> {
            if (heartbeatAckPending.getAndSet(false) && readyAt != null) {
              ackAt = Instant.now();
              try { repo.heartbeat(botId); }
              catch (Exception e) { Events.warn("bot","heartbeat_save_failed",e,"botId",botId); }
            }
          }
          default -> log("DEBUG", "GATEWAY_PACKET_IGNORED", "已忽略未处理的 QQ 网关数据包");
        }
      } catch (Exception e) {
        Events.warn("bot","packet_invalid",e,"botId",botId);
        log("WARN", "GATEWAY_PACKET_INVALID", "QQ 官方网关数据包解析失败");
      }
    }

    private void handleHello(long attempt, GatewayListener listener, JsonNode packet) {
      long interval = packet.path("d").path("heartbeat_interval").asLong(0);
      if (interval < 1) {
        listener.terminate(4000, "invalid heartbeat interval");
        return;
      }
      heartbeatIntervalMs = interval;
      scheduleHeartbeat(attempt, interval);
      if (sessionId != null && lastSequence >= 0) sendResume(attempt, listener.token);
      else sendIdentify(attempt, listener.token);
    }

    private void handleDispatch(JsonNode packet) {
      String type = packet.path("t").asText("");
      JsonNode data = packet.path("d");
      if ("READY".equals(type)) {
        sessionId = data.path("session_id").asText("");
        if (sessionId.isBlank()) {
          initialReady.completeExceptionally(new ApiException(502, "BOT_GATEWAY_PROTOCOL_ERROR", "QQ 官方网关未返回会话标识"));
          return;
        }
        readyOnce.set(true);
        reconnectAttempt.set(0);
        markGatewayRunning();
        initialReady.complete(null);
        log("INFO", "GATEWAY_READY", "QQ 官方 WebSocket 长连接已建立");
        return;
      }
      if ("RESUMED".equals(type)) {
        readyOnce.set(true);
        reconnectAttempt.set(0);
        markGatewayRunning();
        initialReady.complete(null);
        log("INFO", "GATEWAY_RESUMED", "QQ 官方 WebSocket 会话已恢复");
        return;
      }

      String eventId = data.path("id").asText("");
      if (!type.matches("[A-Z0-9_]{1,80}")) return;
      log("DEBUG", "GATEWAY_EVENT_RECEIVED", "收到 QQ 事件 " + type);
      try {
        eventHandler.accept(new Event(eventId, type, data));
      } catch (Exception e) {
        Events.error("bot","gateway_handler_failed",e,"botId",botId);
        log("ERROR", "GATEWAY_EVENT_FAILED", "QQ 官方消息事件处理失败");
      }
    }

    private void handleInvalidSession(JsonNode packet, GatewayListener listener) {
      boolean resumable = packet.path("d").asBoolean(false);
      if (!resumable) {
        sessionId = null;
        lastSequence = -1;
        official.invalidateToken(botId);
      }
      requestReconnect(listener, 3_000);
    }

    private void sendIdentify(long attempt, String token) {
      Map<String, Object> properties = new LinkedHashMap<>();
      properties.put("$os", System.getProperty("os.name", "unknown"));
      properties.put("$browser", "StudyFlow");
      properties.put("$device", "StudyFlow");

      Map<String, Object> data = new LinkedHashMap<>();
      data.put("token", "QQBot " + token);
      // This intent covers QQ private messages and group @ messages.
      data.put("intents", 1 << 25);
      data.put("shard", new int[] {0, 1});
      data.put("properties", properties);
      sendPacket(attempt, Map.of("op", 2, "d", data));
    }

    private void sendResume(long attempt, String token) {
      Map<String, Object> data = new LinkedHashMap<>();
      data.put("token", "QQBot " + token);
      data.put("session_id", sessionId);
      data.put("seq", lastSequence);
      sendPacket(attempt, Map.of("op", 6, "d", data));
    }

    private void scheduleHeartbeat(long attempt, long interval) {
      ScheduledFuture<?> previous = heartbeatTask;
      if (previous != null) previous.cancel(false);
      long initialDelay = ThreadLocalRandom.current().nextLong(Math.max(1, interval));
      long period = Math.max(1_000, interval * 4 / 5);
      heartbeatTask = scheduler.scheduleAtFixedRate(Trace.independent(() -> {
        Trace.bind("botId",botId);
        if (generation.get() != attempt || stopped.get()) return;
        WebSocket current = socket;
        if (current == null) return;
        if (!heartbeatAckPending.compareAndSet(false, true)) {
          log("WARN","GATEWAY_HEARTBEAT_TIMEOUT","QQ 网关心跳未确认，正在重连");
          terminateAttempt(attempt);
          return;
        }
        sendHeartbeat(attempt);
      }), initialDelay, period, TimeUnit.MILLISECONDS);
    }

    private void sendHeartbeat(long attempt) {
      Map<String, Object> packet = new LinkedHashMap<>();
      packet.put("op", 1);
      packet.put("d", lastSequence < 0 ? null : lastSequence);
      sendPacket(attempt, packet);
    }

    private void sendPacket(long attempt, Map<String, Object> packet) {
      if (generation.get() != attempt || stopped.get()) return;
      WebSocket current = socket;
      if (current == null) return;
      try {
        current.sendText(json.writeValueAsString(packet), true).whenComplete((ignored, error) -> {
          if (error != null) {
            try(var scope=Trace.background()){Events.warn("bot","gateway_write_failed",error,"botId",botId);}
            terminateAttempt(attempt);
          }
        });
      } catch (Exception e) {
        Events.warn("bot","gateway_send_failed",e,"botId",botId);
        terminateAttempt(attempt);
      }
    }

    private void terminateAttempt(long attempt) {
      var listener = currentListener;
      if (listener != null && listener.attempt == attempt) listener.terminate(1006,"connection lost");
    }

    private void requestReconnect(GatewayListener listener, long delayMs) {
      listener.reconnectDelayMs = delayMs;
      WebSocket current = socket;
      if (current == null) return;
      current.sendClose(WebSocket.NORMAL_CLOSURE, "reconnect requested")
          .whenComplete((ignored, error) -> {
            if (error != null) listener.terminate(WebSocket.NORMAL_CLOSURE, "reconnect requested");
          });
    }

    private void disconnected(long attempt, GatewayListener listener, int closeCode, String reason) {
      if (!listener.terminalHandled.compareAndSet(false, true)) return;
      if (generation.get() != attempt || stopped.get()) return;
      generation.incrementAndGet();
      readyAt = null;
      ackAt = null;
      socket = null;
      ScheduledFuture<?> heartbeat = heartbeatTask;
      if (heartbeat != null) heartbeat.cancel(false);
      heartbeatAckPending.set(false);
      connecting.set(false);
      if (readyOnce.get()) markGatewayError();

      if (closeCode == 4004) {
        report(NoticeKind.BOT_AUTH);
        official.invalidateToken(botId);
        sessionId = null;
        lastSequence = -1;
      } else if (closeCode == 4006 || closeCode == 4007) {
        sessionId = null;
        lastSequence = -1;
      } else if (closeCode >= 4900 && closeCode <= 4913) {
        sessionId = null;
        lastSequence = -1;
      }

      if (closeCode == 4914 || closeCode == 4915) {
        report(NoticeKind.BOT_DOWN);
        ApiException failure = new ApiException(409, "BOT_GATEWAY_CLOSED", "QQ 官方网关关闭了连接（"+closeCode+"），请核对开放平台配置");
        repo.authStatus(botId,"FAILED",failure.code(),failure.getMessage());
        initialReady.completeExceptionally(failure);
        active.remove(botId, this);
        markGatewayError();
        log("ERROR", "GATEWAY_CLOSED", failure.getMessage());
        return;
      }

      if (!readyOnce.get()) {
        if (closeCode == 4004 || closeCode == 4006 || closeCode == 4007 || closeCode == 4008
            || closeCode == 4009 || listener.reconnectDelayMs >= 0
            || (closeCode >= 4900 && closeCode <= 4913)) {
          scheduleReconnect(listener.reconnectDelayMs, closeCode);
          return;
        }
        initialReady.completeExceptionally(new ApiException(502, "BOT_GATEWAY_CLOSED", "QQ 官方网关关闭了连接（"+closeCode+"），请核对开放平台配置"));
        return;
      }

      long requestedDelay = listener.reconnectDelayMs;
      scheduleReconnect(requestedDelay, closeCode);
      if (closeCode != WebSocket.NORMAL_CLOSURE || requestedDelay < 0)
        log("WARN", "GATEWAY_RECONNECT", "QQ 官方网关连接中断，正在自动重连");
    }

    private void scheduleReconnect(long requestedDelay, int closeCode) {
      if (stopped.get() || !retryScheduled.compareAndSet(false, true)) return;
      if(++consecutiveRetries>=5) report(NoticeKind.BOT_DOWN);
      long delay = requestedDelay >= 0 ? requestedDelay : reconnectDelay(closeCode);
      reconnectTask = scheduler.schedule(Trace.independent(() -> {
        Trace.bind("botId",botId);
        retryScheduled.set(false);
        reconnectTask = null;
        connect();
      }), delay, TimeUnit.MILLISECONDS);
    }

    private long reconnectDelay(int closeCode) {
      if (closeCode == 4008) return TimeUnit.SECONDS.toMillis(60);
      int attempt = reconnectAttempt.getAndIncrement();
      long[] delays = {1, 2, 4, 8, 15, 30, 60};
      return TimeUnit.SECONDS.toMillis(delays[Math.min(attempt, delays.length - 1)]);
    }

    private void log(String level, String category, String message) {
      try {
        repo.log(botId, level, category, message);
      } catch (Exception ignored) {
        Events.warn("bot","event_save_failed",ignored,"botId",botId);
      }
    }

    private void markGatewayRunning() {
      readyAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
      consecutiveRetries=0;
      if(alerted.getAndSet(false)) report(NoticeKind.BOT_UP);
      try {
        repo.connected(botId);
      } catch (Exception ignored) {
        Events.warn("bot","heartbeat_save_failed",ignored,"botId",botId);
      }
    }

    private void markGatewayError() {
      try {
        repo.disconnected(botId);
      } catch (Exception ignored) {
        Events.warn("bot","status_save_failed",ignored,"botId",botId);
      }
    }

    private void close() {
      if (!stopped.compareAndSet(false, true)) return;
      ScheduledFuture<?> heartbeat = heartbeatTask;
      if (heartbeat != null) heartbeat.cancel(false);
      ScheduledFuture<?> reconnect = reconnectTask;
      if (reconnect != null) reconnect.cancel(false);
      WebSocket current = socket;
      if (current != null) {
        try {
          current.sendClose(WebSocket.NORMAL_CLOSURE, "StudyFlow stopped");
        } catch (Exception ignored) {
          current.abort();
        }
      }
      initialReady.completeExceptionally(new ApiException(409, "BOT_GATEWAY_STOPPED", "QQ 官方机器人已停止"));
    }

    private final class GatewayListener implements WebSocket.Listener {
      private final long attempt;
      private final String token;
      private final StringBuilder fragments = new StringBuilder();
      private final AtomicBoolean terminalHandled = new AtomicBoolean();
      private volatile long reconnectDelayMs = -1;

      private GatewayListener(long attempt, String token) {
        this.attempt = attempt;
        this.token = token;
      }

      @Override
      public void onOpen(WebSocket webSocket) {
        if (generation.get() != attempt || stopped.get()) {
          webSocket.abort();
          return;
        }
        currentListener = this;
        socket = webSocket;
        connecting.set(false);
        webSocket.request(1);
      }

      @Override
      public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        fragments.append(data);
        if (last) {
          String packet = fragments.toString();
          fragments.setLength(0);
          try(var scope=Trace.background()){
            Trace.bind("botId",botId);Trace.bind("userId",userId);
            handlePacket(attempt, this, packet);
          }
        }
        webSocket.request(1);
        return CompletableFuture.completedFuture(null);
      }

      @Override
      public CompletionStage<?> onBinary(WebSocket webSocket, java.nio.ByteBuffer data, boolean last) {
        webSocket.request(1);
        return CompletableFuture.completedFuture(null);
      }

      @Override
      public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        try(var scope=Trace.background()){Trace.bind("botId",botId);disconnected(attempt, this, statusCode, reason);}
        return CompletableFuture.completedFuture(null);
      }

      @Override
      public void onError(WebSocket webSocket, Throwable error) {
        try(var scope=Trace.background()){
          Trace.bind("botId",botId);Events.warn("bot","gateway_disconnected",error);
          disconnected(attempt, this, 1006, error.getMessage() == null ? "" : error.getMessage());
        }
        webSocket.abort();
      }

      private void terminate(int statusCode, String reason) {
        WebSocket current = socket;
        if (generation.get()!=attempt || terminalHandled.get()) return;
        disconnected(attempt, this, statusCode, reason);
        if (current != null) current.abort();
      }
    }
  }
}
