package cn.pottercoding.utils;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;

public class PdfReaderUtil {

    /**
     * 读取PDF文件为纯文本
     */
    public static String readPdfToString(String pdfPath) throws IOException {
        try (PDDocument document = PDDocument.load(new File(pdfPath))) {
            PDFTextStripper stripper = new PDFTextStripper();
            // 按顺序读取文本
            stripper.setSortByPosition(true);
            return stripper.getText(document).trim();
        }
    }
}
