import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Draws the LEAKLENS icon: a lens over an exposed credential. Each size is drawn separately, so
 * small ones stay sharp. Only needed when the design changes. Run it from the project folder:
 *
 * <pre>java packaging/IconMaker.java</pre>
 *
 * With a folder as argument, it draws the images for the Microsoft Store package there instead.
 * With a folder and a size, it draws one image, such as the icon of 300 pixels for the listing.
 */
class IconMaker {

    private static final int[] ICO_SIZES = {16, 20, 24, 32, 40, 48, 64, 256};
    private static final int[] WINDOW_SIZES = {16, 32, 48, 256};

    public static void main(String[] args) throws IOException {
        if (args.length == 1) {
            drawStoreImages(Path.of(args[0]));
            return;
        }
        if (args.length == 2) {
            int size = Integer.parseInt(args[1]);
            Files.write(Path.of(args[0], "icon-" + size + ".png"), png(draw(size)));
            return;
        }
        for (int size : WINDOW_SIZES) {
            String name = size == 256 ? "leaklens.png" : "leaklens-" + size + ".png";
            Files.write(Path.of("src/main/resources/icons", name), png(draw(size)));
        }
        Files.write(Path.of("packaging/leaklens.ico"), ico());
    }

    private static void drawStoreImages(Path folder) throws IOException {
        Files.write(folder.resolve("StoreLogo.png"), png(draw(50)));
        for (int size : new int[] {44, 150}) {
            Files.write(folder.resolve("Square" + size + "x" + size + "Logo.png"),
                    png(draw(size)));
        }
    }

    private static BufferedImage draw(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        graphics.scale(size / 256.0, size / 256.0);
        boolean small = size < 32; // Thin lines would turn grey at this size.
        graphics.setColor(new Color(0x1e2126));
        graphics.fill(new RoundRectangle2D.Double(0, 0, 256, 256, 56, 56));
        graphics.setColor(new Color(0xe4e6ea));
        graphics.setStroke(new BasicStroke(small ? 28 : 20, BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND));
        graphics.draw(new Line2D.Double(157, 157, 206, 206));
        double radius = small ? 66 : 60;
        graphics.draw(circle(110, radius));
        graphics.setColor(new Color(0xc8435a));
        graphics.fill(circle(110, small ? 30 : 24));
        graphics.dispose();
        return image;
    }

    private static Ellipse2D circle(double centre, double radius) {
        return new Ellipse2D.Double(centre - radius, centre - radius, 2 * radius, 2 * radius);
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    /** An .ico file is a list of images. Java cannot write one, but the format is simple. */
    private static byte[] ico() throws IOException {
        List<byte[]> images = new ArrayList<>();
        for (int size : ICO_SIZES) {
            images.add(size == 256 ? png(draw(size)) : bitmap(draw(size)));
        }
        int offset = 6 + 16 * images.size();
        ByteBuffer file = littleEndian(offset + images.stream().mapToInt(image -> image.length).sum());
        file.putShort((short) 0).putShort((short) 1).putShort((short) images.size());
        for (int i = 0; i < images.size(); i++) {
            byte size = (byte) ICO_SIZES[i]; // 256 becomes 0, which is what the format asks for.
            file.put(size).put(size).putShort((short) 0).putShort((short) 1).putShort((short) 32);
            file.putInt(images.get(i).length).putInt(offset);
            offset += images.get(i).length;
        }
        images.forEach(file::put);
        return file.array();
    }

    /** Older parts of Windows only read small icons as bitmaps, which are stored upside down. */
    private static byte[] bitmap(BufferedImage image) {
        int size = image.getWidth();
        int maskBytes = (size + 31) / 32 * 4 * size;
        ByteBuffer data = littleEndian(40 + size * size * 4 + maskBytes);
        data.putInt(40).putInt(size).putInt(size * 2).putShort((short) 1).putShort((short) 32);
        data.position(40);
        for (int y = size - 1; y >= 0; y--) {
            for (int x = 0; x < size; x++) {
                data.putInt(image.getRGB(x, y));
            }
        }
        return data.array();
    }

    private static ByteBuffer littleEndian(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }
}
