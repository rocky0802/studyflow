package com.studyflow.attachment.parser;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import java.nio.file.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.helpers.DefaultHandler;

/** Executed in a separate heap. No Spring context, model credentials or network parsing. */
public final class DocumentWorker {
  public static void main(String[] args) throws Exception {
    String ext=args[1];var out=new DocumentText();
    if(args.length==4) {
      int page=Integer.parseInt(args[3])-1;
      try(var pdf=Loader.loadPDF(Path.of(args[0]).toFile())) {
        if(!pdf.getCurrentAccessPermission().canExtractContent()) System.exit(4);
        if(page==-1) { Files.writeString(Path.of(args[2]),Integer.toString(pdf.getNumberOfPages()));return; }
        if(page<0 || page>=pdf.getNumberOfPages()) System.exit(4);
        var box=pdf.getPage(page).getCropBox();
        float scale=Math.min(2f,1800f/Math.max(box.getWidth(),box.getHeight()));
        var renderer=new org.apache.pdfbox.rendering.PDFRenderer(pdf);renderer.setSubsamplingAllowed(true);
        var image=renderer.renderImage(page,scale);
        javax.imageio.ImageIO.write(image,"png",Path.of(args[2]).toFile());
      }
      return;
    }
    DocumentParser parser=switch(ext) {
      case "doc","docx","ppt","pptx","xls","xlsx" -> new OfficeParser();
      case "pdf" -> DocumentWorker::pdf;
      default -> DocumentWorker::text;
    };
    parser.extract(Path.of(args[0]),ext,out);
    if(out.toString().isBlank()) System.exit(3);
    Files.writeString(Path.of(args[2]),out.toString());
  }
  private static void pdf(Path file,String ext,DocumentText out) throws Exception {
    try(var doc=Loader.loadPDF(file.toFile())) {
      if(!doc.getCurrentAccessPermission().canExtractContent()) System.exit(4);
      boolean first=true;
      var stripper=new PDFTextStripper();
      for(int i=1;i<=doc.getNumberOfPages() && !out.full();i++) {
        stripper.setStartPage(i);stripper.setEndPage(i);
        String value=stripper.getText(doc);
        if(!value.isBlank()) {
          if(first){
            var info=doc.getDocumentInformation();
            String meta="PDF 共 "+doc.getNumberOfPages()+" 页；标题："+java.util.Objects.toString(info.getTitle(),"未提供")+"；作者："+java.util.Objects.toString(info.getAuthor(),"未提供");
            out.line(meta.substring(0,Math.min(400,meta.length())));first=false;
          }
          out.line("[第 "+i+" 页]");out.line(value);
        }
      }
    }catch(org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e){System.exit(5);}
    catch(java.io.IOException e){System.exit(6);}
  }
  private static void text(Path file,String ext,DocumentText out) throws Exception {
    if(ext.equals("json")) {
      try(var parser=new ObjectMapper().getFactory().createParser(file.toFile())) {
        if(parser.nextToken()==null) throw new IllegalArgumentException();
        parser.skipChildren();if(parser.nextToken()!=null) throw new IllegalArgumentException();
      }
    }
    if(ext.equals("xml")) {
      var factory=SAXParserFactory.newInstance();factory.setXIncludeAware(false);
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
      factory.setFeature("http://xml.org/sax/features/external-general-entities",false);
      factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
      factory.newSAXParser().parse(file.toFile(),new DefaultHandler());
    }
    try(var reader=Files.newBufferedReader(file)) {
      if(ext.equals("html")) {
        new javax.swing.text.html.parser.ParserDelegator().parse(reader,new javax.swing.text.html.HTMLEditorKit.ParserCallback(){
          private boolean body;
          private String heading="";
          public void handleStartTag(javax.swing.text.html.HTML.Tag tag,javax.swing.text.MutableAttributeSet attrs,int pos) {
            if(tag==javax.swing.text.html.HTML.Tag.BODY) body=true;
            if(tag.toString().matches("h[1-6]")) heading="#".repeat(tag.toString().charAt(1)-'0')+" ";
          }
          public void handleEndTag(javax.swing.text.html.HTML.Tag tag,int pos) {
            if(tag==javax.swing.text.html.HTML.Tag.BODY) body=false;
            if(tag.toString().matches("h[1-6]")) heading="";
          }
          public void handleText(char[] data,int pos) { if(body && !out.full()) out.line(heading+new String(data)); }
        },true);
      } else if(ext.equals("csv") || ext.equals("tsv")) {
        try(var rows=(ext.equals("csv")?CSVFormat.DEFAULT:CSVFormat.TDF).parse(reader)) {
          for(var row:rows) { out.line(String.join("\t",row));if(out.full()) break; }
        }
      } else {
        String line;
        while((line=reader.readLine())!=null) {
          if(line.chars().anyMatch(c->c<32 && c!='\t' && c!='\f')) throw new IllegalArgumentException();
          out.line(line);
        }
      }
    }
  }
}
