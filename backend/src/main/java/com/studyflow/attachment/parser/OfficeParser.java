package com.studyflow.attachment.parser;

import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.sl.usermodel.*;
import org.apache.poi.ss.usermodel.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import java.util.stream.Collectors;

final class OfficeParser implements DocumentParser {
  private void checkArchive(Path file,String ext) throws Exception {
    try(var zip=new ZipFile(file.toFile())) {
      String expected=switch(ext) {case "docx" -> "word/document.xml";case "xlsx" -> "xl/workbook.xml";default -> "ppt/presentation.xml";};
      if(zip.size()>4096 || zip.getEntry(expected)==null) throw new IllegalArgumentException();
      long total=0;
      for(var it=zip.entries();it.hasMoreElements();) {
        var e=it.nextElement();long n=e.getSize();
        if(n<0 || n>32L*1024*1024 || (total+=n)>128L*1024*1024 || n>Math.max(102400,e.getCompressedSize()*100)
            || e.getName().toLowerCase(Locale.ROOT).endsWith("vbaproject.bin")) throw new IllegalArgumentException();
      }
    }
  }
  public void extract(Path file,String ext,DocumentText out) throws Exception {
    if(ext.endsWith("x")) checkArchive(file,ext);
    try(var in=Files.newInputStream(file)) {
      switch(ext) {
        case "docx" -> {
          try(var doc=new XWPFDocument(in)) {
            for(var item:doc.getBodyElements()) {
              if(item instanceof XWPFParagraph p) out.line((p.getStyle()!=null && p.getStyle().startsWith("Heading")?"# ":"")+p.getText());
              if(item instanceof XWPFTable t) for(var row:t.getRows()) out.line(row.getTableCells().stream().map(XWPFTableCell::getText).collect(Collectors.joining("\t")));
              if(out.full()) break;
            }
          }
        }
        case "doc" -> { try(var doc=new HWPFDocument(in)) { out.line(doc.getRange().text().replace('\r','\n').replace('\007','\t')); } }
        case "ppt","pptx" -> {
          try(var slides=SlideShowFactory.create(in)) {
            int n=0;
            for(var slide:slides.getSlides()) {
              out.line("[幻灯片 "+(++n)+"]");
              for(var shape:slide.getShapes()) if(shape instanceof TextShape<?,?> text) out.line(text.getText());
              if(out.full()) break;
            }
          }
        }
        case "xls","xlsx" -> {
          try(var book=WorkbookFactory.create(in)) {
            var fmt=new DataFormatter(Locale.ROOT);
            for(var sheet:book) {
              out.line("[工作表 "+sheet.getSheetName()+"]");
              for(var row:sheet) {
                var line=new StringBuilder();
                for(var cell:row) {
                  line.append(cell.getAddress()).append('=').append(fmt.formatCellValue(cell)).append('\t');
                  if(line.length()>DocumentText.LIMIT) break;
                }
                out.line(line.toString());if(out.full()) return;
              }
            }
          }
        }
        default -> throw new IllegalArgumentException();
      }
    }
  }
}
