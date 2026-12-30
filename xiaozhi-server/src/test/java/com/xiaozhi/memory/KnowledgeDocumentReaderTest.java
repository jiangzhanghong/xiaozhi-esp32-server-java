package com.xiaozhi.memory;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class KnowledgeDocumentReaderTest {
    private static String read(String name, byte[] bytes) {
        return KnowledgeDocumentReader.read(new MockMultipartFile("file", name, null, bytes)).content();
    }

    @Test
    void readsUtf8TextAndRejectsInvalidInput() {
        byte[] content = "示例内容".getBytes(StandardCharsets.UTF_8);
        for (String name : List.of("a.TXT", "a.md", "a.csv")) {
            assertThat(read(name, content)).isEqualTo("示例内容");
        }
        for (String name : List.of("../a.txt", "a\nb.txt", "a.docx", "a.exe", "a.pdf")) {
            assertThatIllegalArgumentException().isThrownBy(() -> read(name, content));
        }
        assertThatIllegalArgumentException().isThrownBy(() -> read("a.txt", new byte[]{-1}));
        assertThatIllegalArgumentException().isThrownBy(() -> read("a.txt", "a".repeat(50000).getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void extractsPdfText() throws IOException {
        assertThat(read("a.pdf", pdf("Guide"))).isEqualTo("Guide");
        byte[] oversized = pdf("A".repeat(50_000));
        assertThatIllegalArgumentException().isThrownBy(() -> read("a.pdf", oversized));
    }

    private byte[] pdf(String text) throws IOException {
        var output = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 80);
                stream.showText(text);
                stream.endText();
            }
            doc.save(output);
        }
        return output.toByteArray();
    }

    @Test
    void extractsDocxAndRejectsDtdAndOversizeContent() throws IOException {
        assertThat(read("a.docx", word("<w:p xmlns:w='urn:word'><w:t>测试</w:t></w:p>"))).isEqualTo("测试");
        assertThatIllegalArgumentException().isThrownBy(() -> read("a.docx", word("<!DOCTYPE t><t>text</t>")));
        assertThatIllegalArgumentException().isThrownBy(() -> read("a.docx", word("A".repeat(2_100_000))));
    }

    private byte[] word(String xml) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }
}
