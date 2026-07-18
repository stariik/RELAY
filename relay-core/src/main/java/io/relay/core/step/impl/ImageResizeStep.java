package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.expr.Expressions;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * Resizes the image referenced by {@code from} down to {@code maxWidth}, writing the
 * result into {@code outDir}. Sets origWidth/origHeight/width/height/workPath on the
 * payload so branch steps can classify and sinks can pick the file up.
 */
public class ImageResizeStep implements Step {

    private static final Set<String> WRITABLE = Set.of("png", "jpg", "jpeg", "gif", "bmp");

    private final String from;
    private final int maxWidth;
    private final String outDir;

    public ImageResizeStep(NodeDef def) {
        this.from = Cfg.str(def, "from", "payload.path");
        this.maxWidth = Cfg.integer(def, "maxWidth", 640);
        this.outDir = Cfg.str(def, "outDir", "data/work/resized");
    }

    @Override
    public StepOut apply(ExecContext ctx) throws Exception {
        String src = String.valueOf(ctx.eval(from));
        File srcFile = new File(src);
        BufferedImage img = ImageIO.read(srcFile);
        if (img == null) {
            throw new IOException("not a readable image: " + src);
        }
        int ow = img.getWidth();
        int oh = img.getHeight();
        int nw = Math.min(maxWidth, ow);
        int nh = Math.max(1, (int) Math.round((double) oh * nw / ow));

        Path out = Path.of(outDir).resolve(srcFile.getName());
        Map<String, Object> root = ctx.exprRoot();
        Expressions.setPath(root, "payload.origWidth", ow);
        Expressions.setPath(root, "payload.origHeight", oh);
        Expressions.setPath(root, "payload.width", nw);
        Expressions.setPath(root, "payload.height", nh);
        Expressions.setPath(root, "payload.workPath", out.toString());

        String dims = ow + "x" + oh + " -> " + nw + "x" + nh;
        if (ctx.dryRun) {
            return StepOut.ok("dry-run: would resize " + dims + " into " + out);
        }

        BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        Files.createDirectories(out.getParent());
        String ext = extOf(srcFile.getName());
        ImageIO.write(scaled, WRITABLE.contains(ext) ? (ext.equals("jpg") ? "jpeg" : ext) : "png", out.toFile());
        return StepOut.ok("resized " + dims + " into " + out);
    }

    private static String extOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
    }
}
