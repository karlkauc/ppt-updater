package com.pptupdater.core.pptx;

import org.apache.poi.xslf.usermodel.XSLFShape;

/**
 * Ein benanntes Shape mit seiner Folie.
 *
 * @param slideNumber Foliennummer ab 1, wie in PowerPoint angezeigt
 */
public record NamedShape(int slideNumber, XSLFShape shape) {

    public String name() {
        return shape.getShapeName();
    }

    /** Lesbare Art des Shapes für Meldungen und die spätere Shape-Liste (F2). */
    public String kind() {
        return ShapeIndex.kindOf(shape);
    }
}
