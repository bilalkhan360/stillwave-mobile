import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Builds every launcher / notification asset from brand/icon.jpg.
 *
 * Run with: java -Djava.awt.headless=true tools/MakeIcons.java
 */
public class MakeIcons {

    static final Color NAVY = new Color(0x16, 0x10, 0x2C);
    static final String[] DENSITIES = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
    static final int[] SIZES = {48, 72, 96, 144, 192};

    public static void main(String[] args) throws Exception {
        File src = new File("brand/icon.jpg");
        if (!src.exists()) {
            System.err.println("brand/icon.jpg missing - run build.sh so it can be decoded");
            System.exit(1);
        }
        BufferedImage art = ImageIO.read(src);

        for (int i = 0; i < DENSITIES.length; i++) {
            int size = SIZES[i];
            String dir = "app/res/mipmap-" + DENSITIES[i];
            mkdir(dir);

            // legacy icon: the full square artwork
            write(scale(art, size), new File(dir, "ic_launcher.png"));

            // adaptive foreground: artwork at 80% of the 108dp canvas so the wave
            // stays inside the 66dp safe zone while still covering the mask
            int canvas = Math.round(size * 108f / 48f);
            BufferedImage layer = new BufferedImage(canvas, canvas, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = layer.createGraphics();
            g.setColor(NAVY);
            g.fillRect(0, 0, canvas, canvas);
            int inner = Math.round(canvas * 0.80f);
            int off = (canvas - inner) / 2;
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(scale(art, inner), off, off, null);
            g.dispose();
            write(layer, new File(dir, "ic_launcher_fg.png"));

            // notification icon: white silhouette derived from the artwork
            String ddir = "app/res/drawable-" + DENSITIES[i];
            mkdir(ddir);
            write(scale(silhouette(art), size), new File(ddir, "ic_stat_wave.png"));
        }

        write(scale(art, 512), new File("brand/icon-512.png"));
        System.out.println("icons generated");
    }

    static void mkdir(String path) {
        File d = new File(path);
        if (!d.exists()) d.mkdirs();
    }

    static void write(BufferedImage img, File out) throws Exception {
        ImageIO.write(img, "png", out);
    }

    static BufferedImage scale(BufferedImage in, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(in, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    /** Alpha follows the pixel's distance from the navy background. */
    static BufferedImage silhouette(BufferedImage in) {
        int w = in.getWidth(), h = in.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        double maxD = Math.sqrt(122 * 122 + 105 * 105 + 207 * 207);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = in.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF, gg = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                double d = Math.sqrt(
                        Math.pow(r - NAVY.getRed(), 2)
                                + Math.pow(gg - NAVY.getGreen(), 2)
                                + Math.pow(b - NAVY.getBlue(), 2));
                double a = d / maxD;
                a = (a - 0.18) / 0.82;
                if (a < 0) a = 0;
                if (a > 1) a = 1;
                out.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
            }
        }
        return out;
    }
}
