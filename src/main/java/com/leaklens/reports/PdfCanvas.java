package com.leaklens.reports;

import java.awt.Color;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Writes text from top to bottom and starts new pages when needed.
 *
 * <p>A PDF has no paragraphs or line breaks, only text at fixed positions. This class does that
 * positioning, so that the report itself can be written as headings and paragraphs. Positions
 * are measured in points (1/72 inch) from the bottom left corner of the page.
 */
class PdfCanvas implements Closeable {

    static final Color TEXT = new Color(0x1e2126);
    static final Color MUTED = new Color(0x5b626d);
    private static final Color LINE = new Color(0xd5d8dd);

    private static final float MARGIN = 50;
    private static final float FOOTER_HEIGHT = 24;
    private static final float LINE_SPACING = 1.4f;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;

    private final PDDocument document = new PDDocument();
    private final Font regular;
    private final Font bold;
    private PDPageContentStream page;
    private float y;

    PdfCanvas() throws IOException {
        regular = new Font(loadFont("segoeui.ttf", Standard14Fonts.FontName.HELVETICA));
        bold = new Font(loadFont("segoeuib.ttf", Standard14Fonts.FontName.HELVETICA_BOLD));
        startPage();
    }

    void title(String text) throws IOException {
        paragraph(text, bold, 20, TEXT, 0, WIDTH);
    }

    /** Starts a section. Keeps the heading together with the first lines below it. */
    void heading(String text) throws IOException {
        gap(16);
        keepTogether(80);
        paragraph(text, bold, 13, TEXT, 0, WIDTH);
        page.setStrokingColor(LINE);
        page.moveTo(MARGIN, y - 2);
        page.lineTo(MARGIN + WIDTH, y - 2);
        page.stroke();
        gap(8);
    }

    /** Writes a small heading, never at the very bottom of a page. */
    void strong(String text, float indent) throws IOException {
        keepTogether(50);
        paragraph(text, bold, 10, TEXT, indent, WIDTH - indent);
    }

    void text(String text, float indent) throws IOException {
        paragraph(text, regular, 10, TEXT, indent, WIDTH - indent);
    }

    void muted(String text, float indent) throws IOException {
        paragraph(text, regular, 9, MUTED, indent, WIDTH - indent);
    }

    /** Writes a name on the left and its value next to it. */
    void field(String name, String value) throws IOException {
        keepTogether(lineHeight(10));
        float top = y;
        paragraph(name, regular, 10, MUTED, 0, 140);
        y = top;
        paragraph(value, regular, 10, TEXT, 150, WIDTH - 150);
    }

    /** Draws one row of a bar chart. Its number is always written, so it can be read exactly. */
    void bar(String name, int value, int largest, Color color) throws IOException {
        keepTogether(lineHeight(10));
        float top = y;
        paragraph(name, regular, 10, TEXT, 0, 140);
        float after = y;
        y = top;
        paragraph(String.valueOf(value), bold, 10, TEXT, 150, 60);
        float length = largest == 0 ? 0 : (WIDTH - 210) * value / largest;
        page.setNonStrokingColor(color);
        page.addRect(MARGIN + 210, top - 11, length, 8);
        page.fill();
        y = after;
    }

    /** Draws a small square in the margin before the next line. */
    void marker(Color color) throws IOException {
        keepTogether(60);
        page.setNonStrokingColor(color);
        page.addRect(MARGIN, y - 10, 7, 7);
        page.fill();
    }

    void gap(float height) {
        y -= height;
    }

    /** Adds page numbers, which need the final number of pages, and writes the file. */
    void save(String footer, OutputStream output) throws IOException {
        page.close();
        int total = document.getNumberOfPages();
        for (int i = 0; i < total; i++) {
            page = new PDPageContentStream(document, document.getPage(i),
                    PDPageContentStream.AppendMode.APPEND, true, true);
            String number = "Page " + (i + 1) + " of " + total;
            write(regular.shorten(footer, 8, WIDTH - 80), regular, 8, MUTED, MARGIN, MARGIN - 14);
            write(number, regular, 8, MUTED,
                    MARGIN + WIDTH - regular.width(number, 8), MARGIN - 14);
            page.close();
        }
        document.save(output);
    }

    @Override
    public void close() throws IOException {
        document.close();
    }

    private void paragraph(String text, Font font, float size, Color color, float indent,
            float width) throws IOException {
        for (String line : font.wrap(font.printable(text), size, width)) {
            keepTogether(lineHeight(size));
            y -= lineHeight(size);
            write(line, font, size, color, MARGIN + indent, y + size * 0.35f);
        }
    }

    private void write(String text, Font font, float size, Color color, float x, float baseline)
            throws IOException {
        page.beginText();
        page.setFont(font.pdf, size);
        page.setNonStrokingColor(color);
        page.newLineAtOffset(x, baseline);
        page.showText(text);
        page.endText();
    }

    private void keepTogether(float height) throws IOException {
        if (y - height < MARGIN + FOOTER_HEIGHT) {
            page.close();
            startPage();
        }
    }

    private void startPage() throws IOException {
        PDPage next = new PDPage(PDRectangle.A4);
        document.addPage(next);
        page = new PDPageContentStream(document, next);
        y = PDRectangle.A4.getHeight() - MARGIN;
    }

    private static float lineHeight(float size) {
        return size * LINE_SPACING;
    }

    /**
     * Uses the Windows font, which covers many languages. Only the used characters are copied
     * into the file. The built-in PDF font is the fallback, but only knows western letters.
     */
    private PDFont loadFont(String windowsFont, Standard14Fonts.FontName fallback)
            throws IOException {
        String windows = System.getenv("WINDIR");
        File file = new File(windows == null ? "C:\\Windows" : windows, "Fonts\\" + windowsFont);
        return file.isFile() ? PDType0Font.load(document, file) : new PDType1Font(fallback);
    }

    /** Measures and wraps text. Remembers the width of each character, which is slow to ask for. */
    private static final class Font {

        private static final float MISSING = -1;

        private final PDFont pdf;
        private final Map<Integer, Float> widths = new HashMap<>();

        Font(PDFont pdf) {
            this.pdf = pdf;
        }

        /**
         * Replaces characters the font cannot show, because PDFBox refuses to write them. Also
         * replaces invisible ones, which could make a file name look like a different name.
         */
        String printable(String text) {
            StringBuilder result = new StringBuilder();
            text.codePoints().forEach(character -> {
                if (Character.isWhitespace(character)) {
                    result.append(' ');
                } else if (Character.isISOControl(character)
                        || Character.getType(character) == Character.FORMAT
                        || width(character) == MISSING) {
                    result.append('?');
                } else {
                    result.appendCodePoint(character);
                }
            });
            return result.toString();
        }

        float width(String text, float size) {
            return (float) text.codePoints().mapToDouble(this::width).sum() * size / 1000;
        }

        /** Splits text at spaces, and inside a word only if the word is longer than a line. */
        List<String> wrap(String text, float size, float width) {
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            float used = 0;
            float space = width(" ", size);
            for (String word : text.split(" ")) {
                float needed = width(word, size);
                if (!line.isEmpty() && used + space + needed > width) {
                    lines.add(line.toString());
                    line.setLength(0);
                    used = 0;
                }
                if (!line.isEmpty()) {
                    line.append(' ');
                    used += space;
                }
                if (needed <= width) {
                    line.append(word);
                    used += needed;
                    continue;
                }
                for (int character : word.codePoints().toArray()) {
                    float next = width(character) * size / 1000;
                    if (used + next > width) {
                        lines.add(line.toString());
                        line.setLength(0);
                        used = 0;
                    }
                    line.appendCodePoint(character);
                    used += next;
                }
            }
            lines.add(line.toString());
            return lines;
        }

        String shorten(String text, float size, float width) {
            List<String> lines = wrap(printable(text), size, width);
            return lines.size() == 1 ? lines.getFirst() : lines.getFirst() + "...";
        }

        private float width(int character) {
            return widths.computeIfAbsent(character, key -> {
                try {
                    return pdf.getStringWidth(Character.toString(key));
                } catch (IOException | IllegalArgumentException e) {
                    return MISSING;
                }
            });
        }
    }
}
