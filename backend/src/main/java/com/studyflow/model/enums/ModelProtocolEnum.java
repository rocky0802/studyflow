package com.studyflow.model.enums;

import java.util.Locale;

public enum ModelProtocolEnum {
  OPENAI_CHAT_COMPLETIONS("chat/completions"), OPENAI_RESPONSES("responses"),
  OPENAI_IMAGE_GENERATIONS("images/generations"), OPENAI_IMAGE_EDITS("images/edits"),
  OPENAI_EMBEDDINGS("embeddings"), OPENAI_AUDIO_TRANSCRIPTIONS("audio/transcriptions"),
  OPENAI_AUDIO_SPEECH("audio/speech"), ANTHROPIC_MESSAGES("messages"), GOOGLE_GENERATE_CONTENT(null),
  RERANK("rerank"), VIDEO_GENERATION(null), CUSTOM(null);

  public final String path;
  ModelProtocolEnum(String path) { this.path=path; }
  public boolean chat() { return this==OPENAI_CHAT_COMPLETIONS || this==OPENAI_RESPONSES; }
  public boolean image() { return this==OPENAI_IMAGE_GENERATIONS || this==OPENAI_IMAGE_EDITS; }
  public String key() { return name().toLowerCase(Locale.ROOT).replace('_','-'); }
  public static ModelProtocolEnum parse(String value) {
    if ("google-gemini".equals(value)) return GOOGLE_GENERATE_CONTENT;
    return valueOf(value.toUpperCase(Locale.ROOT).replace('-','_'));
  }
}
