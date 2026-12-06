import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Play store icon (512x512, 32-bit PNG) and feature graphic (1024x500, 24-bit PNG) for AdRate.
 * From the repo root: java play/graphics/StoreArt.java play/listing/en-US/images
 */
public class StoreArt {
    static final Color PURPLE = new Color(0x5B3FD9), DEEP = new Color(0x3A22A8), GOLD = new Color(0xFFB020);

    /** The launcher star (ic_launcher_foreground.xml, 108x108 viewport). */
    static Path2D star() {
        double[] p = {54,30, 59.64,46.23, 76.83,46.58, 63.13,56.97, 68.11,73.42, 54,63.6, 39.89,73.42, 44.87,56.97, 31.17,46.58, 48.36,46.23};
        Path2D s = new Path2D.Double();
        s.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) s.lineTo(p[i], p[i + 1]);
        s.closePath();
        return s;
    }

    static Graphics2D quality(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        out.mkdirs();

        // Icon: the adaptive icon as the launcher shows it (the middle 72 of 108 units), full square; Play applies the mask.
        BufferedImage icon = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = quality(icon);
        g.setColor(PURPLE);
        g.fillRect(0, 0, 512, 512);
        AffineTransform t = new AffineTransform();
        t.scale(512 / 72.0, 512 / 72.0);
        t.translate(-18, -18);
        g.setColor(GOLD);
        g.fill(t.createTransformedShape(star()));
        g.dispose();
        ImageIO.write(icon, "png", new File(out, "icon.png"));

        // Feature graphic: no alpha, key content kept in the middle.
        BufferedImage fg = new BufferedImage(1024, 500, BufferedImage.TYPE_INT_RGB);
        g = quality(fg);
        g.setPaint(new GradientPaint(0, 0, PURPLE, 1024, 500, DEEP));
        g.fillRect(0, 0, 1024, 500);
        // Soft rings in the background.
        g.setStroke(new BasicStroke(3f));
        for (int i = 0; i < 6; i++) {
            double r = 140 + i * 70;
            g.setColor(new Color(255, 255, 255, 22 - i * 3));
            g.draw(new Ellipse2D.Double(250 - r, 250 - r, 2 * r, 2 * r));
        }
        // Icon tile with the star.
        RoundRectangle2D tile = new RoundRectangle2D.Double(150, 130, 240, 240, 64, 64);
        g.setColor(new Color(0, 0, 0, 60));
        g.fill(new RoundRectangle2D.Double(156, 140, 240, 240, 64, 64));
        g.setColor(PURPLE.brighter());
        g.fill(tile);
        AffineTransform ts = new AffineTransform();
        ts.translate(150, 130);
        ts.scale(240 / 72.0, 240 / 72.0);
        ts.translate(-18, -18);
        g.setColor(GOLD);
        g.fill(ts.createTransformedShape(star()));
        // Title, tagline and a row of rating stars.
        g.setColor(Color.WHITE);
        g.setFont(new Font("DejaVu Sans", Font.BOLD, 96));
        g.drawString("AdRate", 450, 235);
        g.setFont(new Font("DejaVu Sans", Font.PLAIN, 38));
        g.setColor(new Color(0xEDE7FF));
        g.drawString("Watch video ads.", 454, 300);
        g.drawString("Rate them. Say why.", 454, 348);
        for (int i = 0; i < 5; i++) {
            AffineTransform s = new AffineTransform();
            s.translate(450 + i * 54, 372);
            s.scale(48 / 48.0, 48 / 48.0);
            s.translate(-30, -28);
            Shape sh = s.createTransformedShape(star());
            g.setColor(i < 4 ? GOLD : new Color(255, 255, 255, 90));
            g.fill(sh);
        }
        g.dispose();
        ImageIO.write(fg, "png", new File(out, "featureGraphic.png"));
    }
}
