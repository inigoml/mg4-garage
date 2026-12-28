import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws the garage icon in every density. Usage: java IconGenerator.java <res folder> */
public class IconGenerator {
    public static void main(String[] a) throws Exception {
        String[] d = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        int[] t = {48, 72, 96, 144, 192};
        for (int i = 0; i < d.length; i++) {
            BufferedImage im = new BufferedImage(t[i], t[i], BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = im.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(t[i] / 192.0, t[i] / 192.0);
            g.setPaint(new GradientPaint(0, 0, new Color(0x0288D1), 0, 192, new Color(0x01579B)));
            g.fill(new RoundRectangle2D.Double(6, 6, 180, 180, 44, 44));
            Path2D home = new Path2D.Double();
            home.moveTo(96, 34); home.lineTo(162, 76); home.lineTo(162, 156);
            home.lineTo(30, 156); home.lineTo(30, 76); home.closePath();
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.fill(home); g.draw(home);
            g.setColor(new Color(0x01579B));
            for (int y = 88; y <= 142; y += 18) g.fill(new RoundRectangle2D.Double(50, y, 92, 11, 4, 4));
            g.dispose();
            File f = new File(a[0], "mipmap-" + d[i] + "/icon.png");
            f.getParentFile().mkdirs();
            ImageIO.write(im, "png", f);
        }
    }
}
