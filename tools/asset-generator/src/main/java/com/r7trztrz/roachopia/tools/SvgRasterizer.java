package com.r7trztrz.roachopia.tools;

import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.ImageTranscoder;
import org.w3c.dom.Element;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Rasterizes a full design canvas, preserving the alpha channel and registration.
 *
 * @author Simon Tian
 */
final class SvgRasterizer extends ImageTranscoder {
    private final String color;
    private final double extraWidth;

    SvgRasterizer(String color, double extraWidth) {
        this.color = color;
        this.extraWidth = extraWidth;
        addTranscodingHint(KEY_WIDTH, 256f);
        addTranscodingHint(KEY_HEIGHT, 256f);
        addTranscodingHint(KEY_ALLOW_EXTERNAL_RESOURCES, false);
        addTranscodingHint(KEY_EXECUTE_ONLOAD, false);
    }

    byte[] render(Path source, boolean outline) throws Exception {
        return render(source, outline, false, false);
    }

    byte[] renderTool(Path source, boolean foreground) throws Exception {
        return render(source, false, true, foreground);
    }

    private byte[] render(Path source, boolean outline, boolean tool, boolean foreground) throws Exception {
        var factory = DocumentBuilderFactory.newNSInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(source.toFile());
        if (!tool && !"0 0 512 512".equals(document.getDocumentElement().getAttribute("viewBox"))) {
            throw new IOException("Expected a 512 x 512 viewBox in " + source);
        }
        if (tool) {
            Element root = document.getDocumentElement();
            String[] box = root.getAttribute("viewBox").trim().split("\\s+");
            if (box.length != 4 || !(Double.parseDouble(box[2]) > 0)
                    || Double.parseDouble(box[2]) != Double.parseDouble(box[3])) {
                throw new IOException("Expected a square viewBox in " + source);
            }
            if (foreground && !isolateForeground(root)) {
                throw new IOException("Missing foreground in " + source);
            }
        }
        if (outline) {
            // Match the preview's rim pass. Preserve open strokes and solid interiors.
            var paths = document.getElementsByTagNameNS("http://www.w3.org/2000/svg", "path");
            for (int i = 0; i < paths.getLength(); i++) {
                Element path = (Element) paths.item(i);
                double width = Double.parseDouble(path.getAttribute("stroke-width"));
                path.setAttribute("stroke", color);
                path.setAttribute("stroke-width", Double.toString(width + extraWidth));
                if (!"none".equals(path.getAttribute("fill"))) {
                    path.setAttribute("fill", color);
                }
            }
        }
        var bytes = new ByteArrayOutputStream();
        transcode(new TranscoderInput(document), new TranscoderOutput(bytes));
        return bytes.toByteArray();
    }

    // Keep ancestors for inherited paint and transforms, and defs for referenced geometry.
    private static boolean isolateForeground(Element parent) {
        if ("true".equals(parent.getAttribute("data-foreground"))) {
            return true;
        }
        boolean found = false;
        for (var node = parent.getLastChild(); node != null; ) {
            var previous = node.getPreviousSibling();
            if (node instanceof Element child && !"defs".equals(child.getLocalName())) {
                if (isolateForeground(child)) {
                    found = true;
                } else {
                    parent.removeChild(child);
                }
            }
            node = previous;
        }
        return found;
    }

    @Override
    public BufferedImage createImage(int width, int height) {
        return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    }

    @Override
    public void writeImage(BufferedImage image, TranscoderOutput output) throws TranscoderException {
        try {
            if (!ImageIO.write(image, "png", output.getOutputStream())) {
                throw new IOException("PNG encoder unavailable");
            }
        } catch (IOException error) {
            throw new TranscoderException(error);
        }
    }
}
