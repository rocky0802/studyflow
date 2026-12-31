package com.studyflow.common;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class ImageDecoder {
  private ImageDecoder() {}
  public record Decoded(BufferedImage image,String mime) {}

  public static Decoded read(InputStream raw) {
    return read(raw,false);
  }
  public static Decoded readChat(InputStream raw) { return read(raw,true); }
  private static Decoded read(InputStream raw,boolean gif) {
    try(var input=new MemoryCacheImageInputStream(raw)) {
      var readers=ImageIO.getImageReaders(input);
      if(!readers.hasNext()) throw invalid();
      var reader=readers.next();
      try {
        String format=reader.getFormatName().toLowerCase(Locale.ROOT);
        if(format.equals("jpg")) format="jpeg";
        if(!Set.of("jpeg","png","webp").contains(format) && !(gif && format.equals("gif"))) throw invalid();
        reader.setInput(input,true,true);
        int width=reader.getWidth(0),height=reader.getHeight(0);
        if(width<1 || height<1 || (long)width*height>16_000_000) throw ApiException.invalid("图片尺寸过大，像素数不能超过 1600 万");
        var image=reader.read(0);
        if(image==null) throw invalid();
        return new Decoded(image,"image/"+format);
      } finally { reader.dispose(); }
    } catch(IOException | IllegalArgumentException e) { throw invalid(); }
  }
  public static ApiException invalid() { return ApiException.invalid("请使用可正常解码的 JPG、PNG 或 WebP 图片"); }
}
