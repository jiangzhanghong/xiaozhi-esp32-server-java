package com.xiaozhi.memory;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.web.multipart.MultipartFile;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.zip.ZipInputStream;

/** 只保留纯文本，不把文件写到服务器目录。 */
record KnowledgeDocumentReader(String name, String content) {
    private static final int MAX_TEXT_BYTES = 48 * 1024;

    private static final Semaphore PDF_SLOTS = new Semaphore(2);

    static KnowledgeDocumentReader read(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.length() > 128 || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl)
                || file.isEmpty() || file.getSize() > 1024 * 1024) {
            throw new IllegalArgumentException("请上传文件名合法、大小不超过 1 MiB 的非空文档");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        String text;
        try (var input = file.getInputStream()) {
            if (lower.endsWith(".pdf")) {
                if (!PDF_SLOTS.tryAcquire()) {
                    throw new IllegalArgumentException("PDF 解析繁忙，请稍后再试");
                }
                try (var pdf = Loader.loadPDF(input.readAllBytes())) {
                    if (pdf.isEncrypted() || pdf.getNumberOfPages() > 20) {
                        throw new IllegalArgumentException("仅支持不超过 20 页的未加密 PDF");
                    }
                    // PDFBox 先缓存一页的字形再写出文本，两处都必须有上限。
                    var stripper = new PDFTextStripper() {
                        private int glyphs;

                        @Override
                        protected void processTextPosition(TextPosition position) {
                            if (++glyphs > MAX_TEXT_BYTES) {
                                throw new IllegalArgumentException("PDF 字形过多");
                            }
                            super.processTextPosition(position);
                        }
                    };
                    var output = new LimitedText();
                    stripper.writeText(pdf, output);
                    text = output.text.toString();
                } finally {
                    PDF_SLOTS.release();
                }
            } else if (lower.endsWith(".docx")) {
                text = wordText(new ZipInputStream(input));
            } else if (lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv")) {
                text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readAllBytes())).toString();
            } else {
                throw new IllegalArgumentException("仅支持 PDF、DOCX 或 UTF-8 编码的 TXT、Markdown、CSV");
            }
        } catch (IOException | XMLStreamException e) {
            throw new IllegalArgumentException("文档解析失败，请检查文件格式和编码", e);
        }
        text = text.strip();
        if (text.isEmpty() || text.contains("\0") || text.getBytes(StandardCharsets.UTF_8).length > MAX_TEXT_BYTES) {
            throw new IllegalArgumentException("文档应包含不超过 48 KiB 的有效正文");
        }
        return new KnowledgeDocumentReader(name, text);
    }

    private static final class LimitedText extends Writer {
        private final StringBuilder text = new StringBuilder();

        @Override
        public void write(char[] data, int offset, int length) {
            if (length > MAX_TEXT_BYTES - text.length()) {
                throw new IllegalArgumentException("PDF 正文过长");
            }
            text.append(data, offset, length);
        }

        @Override public void flush() {}
        @Override public void close() {}
    }

    private static String wordText(ZipInputStream zip) throws IOException, XMLStreamException {
        try (zip) {
            int remaining = 2 * 1024 * 1024;
            for (int i = 0; i < 128; i++) {
                var entry = zip.getNextEntry();
                if (entry == null) {
                    break;
                }
                byte[] bytes = zip.readNBytes(remaining + 1);
                remaining -= bytes.length;
                if (remaining < 0) {
                    throw new IllegalArgumentException("文档解压后过大");
                }
                if (entry.getName().equals("word/document.xml")) {
                    return paragraphs(bytes);
                }
            }
        }
        throw new IllegalArgumentException("未找到 DOCX 正文");
    }

    private static String paragraphs(byte[] bytes) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
        StringBuilder text = new StringBuilder();
        try {
            while (reader.hasNext()) {
                int type = reader.next();
                if (type == XMLStreamConstants.DTD) {
                    throw new IllegalArgumentException("文档不允许引用 DTD");
                }
                if (type == XMLStreamConstants.START_ELEMENT && reader.getLocalName().equals("t")) {
                    text.append(reader.getElementText());
                } else if (type == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("p")) {
                    text.append('\n');
                }
            }
        } finally {
            reader.close();
        }
        return text.toString();
    }
}
