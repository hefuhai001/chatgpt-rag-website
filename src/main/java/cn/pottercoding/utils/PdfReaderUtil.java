package cn.pottercoding.utils;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

public class PdfReaderUtil {

    /**
     * 读取 PDF 文件为纯文本
     */
    public static String readPdfToString(String pdfPath) throws IOException {
        try (PDDocument document = PDDocument.load(new File(pdfPath))) {
            return extractText(document);
        }
    }

    /**
     * 从输入流读取 PDF 为纯文本（用于浏览器上传）
     */
    public static String readPdfToString(InputStream inputStream) throws IOException {
        try (PDDocument document = PDDocument.load(inputStream)) {
            return extractText(document);
        }
    }

    private static String extractText(PDDocument document) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        // 按顺序读取文本
        stripper.setSortByPosition(true);
        return stripper.getText(document).trim();
    }
}
