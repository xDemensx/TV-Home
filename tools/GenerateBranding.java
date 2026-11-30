import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Reproducible, static DM Launcher artwork. Run from the repository root with JDK 17. */
public final class GenerateBranding {
    static final Color BACK = new Color(0x101419), INK = new Color(0xdce8ee);
    static final Path ROOT = Path.of("").toAbsolutePath().normalize();
    static final Path RES = ROOT.resolve("launcher/app/src/main/res");
    static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    static Shape screen, letters, stand;
    static Font font;

    static String n(double v) { return String.format(Locale.ROOT,"%.3f",v).replaceAll("\\.?0+$",""); }
    static String path(Shape shape) {
        StringBuilder s=new StringBuilder();double[] c=new double[6];
        for(PathIterator it=shape.getPathIterator(null);!it.isDone();it.next()) {
            int type=it.currentSegment(c), count=switch(type){case 0,1 -> 2;case 2 -> 4;case 3 -> 6;default -> 0;};
            s.append(switch(type){case 0 -> "M";case 1 -> "L";case 2 -> "Q";case 3 -> "C";default -> "Z";});
            for(int i=0;i<count;i++){if(i>0)s.append(',');s.append(n(c[i]));}
        }return s.toString();
    }
    static void text(Path file,String value)throws Exception {Files.createDirectories(file.getParent());Files.writeString(file,value,StandardCharsets.UTF_8);}
    static String markPaths() {return "<path fill=\"#dce8ee\" d=\""+path(screen)+"\"/><path fill=\"#dce8ee\" d=\""+path(letters)+"\"/><path fill=\"#dce8ee\" d=\""+path(stand)+"\"/>";}
    static String vector(boolean background,boolean adaptive) {
        StringBuilder s=new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" android:width=\"108dp\" android:height=\"108dp\" android:viewportWidth=\"512\" android:viewportHeight=\"512\">\n");
        if(background)s.append("    <path android:fillColor=\"#101419\" android:pathData=\"M0,0H512V512H0Z\"/>\n");
        if(adaptive)s.append("    <group android:pivotX=\"256\" android:pivotY=\"256\" android:scaleX=\"0.84\" android:scaleY=\"0.84\">\n");
        for(Shape shape:new Shape[]{screen,letters,stand})s.append("        <path android:fillColor=\"#DCE8EE\" android:pathData=\"").append(path(shape)).append("\"/>\n");
        if(adaptive)s.append("    </group>\n");return s.append("</vector>\n").toString();
    }
    static Graphics2D graphics(BufferedImage image) {
        Graphics2D g=image.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);return g;
    }
    static void mark(Graphics2D g) {g.setColor(INK);g.fill(screen);g.fill(letters);g.fill(stand);}
    static void icon(Path file,int size)throws Exception {
        BufferedImage b=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);Graphics2D g=graphics(b);g.scale(size/512d,size/512d);g.setColor(BACK);g.fill(new RoundRectangle2D.Double(0,0,512,512,108,108));mark(g);g.dispose();Files.createDirectories(file.getParent());ImageIO.write(b,"png",file.toFile());
    }
    static Shape title() {
        Shape glyphs=font.deriveFont(Font.PLAIN,105f).createGlyphVector(FRC,"DM Launcher").getOutline();Area raw=new Area(glyphs);raw.add(new Area(new BasicStroke(3.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND).createStrokedShape(glyphs)));Rectangle2D bounds=raw.getBounds2D();double scale=Math.min(1,655d/bounds.getWidth());
        AffineTransform t=new AffineTransform();t.translate(510,360-bounds.getHeight()*scale/2);t.scale(scale,scale);t.translate(-bounds.getX(),-bounds.getY());return t.createTransformedShape(raw);
    }
    static void banner(Path file,int width,int height)throws Exception {
        BufferedImage b=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);Graphics2D g=graphics(b);g.scale(width/1280d,height/720d);g.setColor(BACK);g.fillRect(0,0,1280,720);
        AffineTransform saved=g.getTransform();g.translate(75,150);g.scale(.79,.79);mark(g);g.setTransform(saved);g.setColor(INK);g.fill(title());g.dispose();Files.createDirectories(file.getParent());ImageIO.write(b,"png",file.toFile());
    }
    static void masks(Path file)throws Exception {
        BufferedImage b=new BufferedImage(1200,360,BufferedImage.TYPE_INT_RGB);Graphics2D g=graphics(b);g.setColor(new Color(0xe8edf1));g.fillRect(0,0,1200,360);g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,22));
        String[] labels={"Square","Rounded square","Circle","Small icons"};
        for(int i=0;i<4;i++){
            Graphics2D p=(Graphics2D)g.create();p.translate(55+i*295,38);Shape clip=i==2?new Ellipse2D.Double(0,0,220,220):i==1?new RoundRectangle2D.Double(0,0,220,220,72,72):new Rectangle2D.Double(0,0,220,220);
            if(i<3){p.clip(clip);p.setColor(BACK);p.fillRect(0,0,220,220);p.scale(220d/512,220d/512);p.translate(256,256);p.scale(.84,.84);p.translate(-256,-256);mark(p);}else{
                for(int size:new int[]{32,48,64}){Graphics2D q=(Graphics2D)p.create();q.translate((size-32)*4,80);q.scale(size/512d,size/512d);q.setColor(BACK);q.fill(new RoundRectangle2D.Double(0,0,512,512,108,108));mark(q);q.dispose();}
            }p.dispose();g.setColor(BACK);g.drawString(labels[i],55+i*295,300);
        }g.dispose();ImageIO.write(b,"png",file.toFile());
    }
    public static void main(String[] args)throws Exception {
        font=Font.createFont(Font.TRUETYPE_FONT,RES.resolve("font/outfit.ttf").toFile());
        Area frame=new Area(new RoundRectangle2D.Double(74,128,364,242,100,100));frame.subtract(new Area(new RoundRectangle2D.Double(94,148,324,202,62,62)));screen=frame;
        Path2D d=new Path2D.Double();d.moveTo(124,178);d.lineTo(177,178);d.curveTo(221,178,246,204,246,249);d.curveTo(246,294,221,320,177,320);d.lineTo(124,320);d.quadTo(118,320,118,314);d.lineTo(118,184);d.quadTo(118,178,124,178);d.closePath();
        Path2D counter=new Path2D.Double();counter.moveTo(148,207);counter.lineTo(174,207);counter.curveTo(202,207,216,221,216,249);counter.curveTo(216,277,202,291,174,291);counter.lineTo(148,291);counter.closePath();Area initials=new Area(d);initials.subtract(new Area(counter));
        Path2D m=new Path2D.Double();m.moveTo(275,178);m.lineTo(291,178);m.lineTo(334,226);m.lineTo(377,178);m.lineTo(393,178);m.quadTo(399,178,399,184);m.lineTo(399,314);m.quadTo(399,320,393,320);m.lineTo(374,320);m.quadTo(368,320,368,314);m.lineTo(368,235);m.lineTo(341,266);m.quadTo(334,274,327,266);m.lineTo(300,235);m.lineTo(300,314);m.quadTo(300,320,294,320);m.lineTo(275,320);m.quadTo(269,320,269,314);m.lineTo(269,184);m.quadTo(269,178,275,178);m.closePath();initials.add(new Area(m));letters=initials;
        Area base=new Area(new Rectangle2D.Double(242,370,28,34));base.add(new Area(new RoundRectangle2D.Double(197,395,118,20,20,20)));stand=base;
        Path docs=ROOT.resolve("docs/branding");Files.createDirectories(docs);
        text(docs.resolve("dm-launcher-icon.svg"),"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1024\" height=\"1024\" viewBox=\"0 0 512 512\"><rect width=\"512\" height=\"512\" rx=\"54\" fill=\"#101419\"/>"+markPaths()+"</svg>\n");
        text(docs.resolve("dm-launcher-banner.svg"),"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1280\" height=\"720\" viewBox=\"0 0 1280 720\"><rect width=\"1280\" height=\"720\" fill=\"#101419\"/><g transform=\"translate(75 150) scale(.79)\">"+markPaths()+"</g><path fill=\"#dce8ee\" d=\""+path(title())+"\"/></svg>\n");
        icon(docs.resolve("dm-launcher-icon.png"),1024);banner(docs.resolve("dm-launcher-banner.png"),1280,720);
        banner(RES.resolve("drawable-nodpi/banner.png"),320,180);
        String[] densities={"mdpi","hdpi","xhdpi","xxhdpi","xxxhdpi"};int[] sizes={48,72,96,144,192};
        for(int i=0;i<densities.length;i++)icon(RES.resolve("mipmap-"+densities[i]+"/ic_launcher.png"),sizes[i]);
        text(RES.resolve("drawable/dm_launcher_foreground.xml"),vector(false,true));
        text(RES.resolve("mipmap-anydpi-v26/ic_launcher.xml"),"<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<adaptive-icon xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <background android:drawable=\"@color/dm_launcher_background\"/>\n    <foreground android:drawable=\"@drawable/dm_launcher_foreground\"/>\n</adaptive-icon>\n");
        text(RES.resolve("values/branding.xml"),"<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <color name=\"dm_launcher_background\">#101419</color>\n</resources>\n");
        Files.deleteIfExists(RES.resolve("mipmap-xhdpi/ic_launcher.jpg"));Files.deleteIfExists(RES.resolve("drawable-nodpi/banner.jpg"));
        Path qa=ROOT.resolve("dist/branding");Files.createDirectories(qa);masks(qa.resolve("DM-Launcher-mask-preview.png"));
        System.out.println("Generated static DM Launcher icon, adaptive layers, TV banner and editable SVG masters.");
    }
}
