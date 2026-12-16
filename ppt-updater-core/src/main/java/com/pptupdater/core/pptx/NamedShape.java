package com.pptupdater.core.pptx;

import org.apache.poi.xslf.usermodel.XSLFShape;

/**
 * A named shape with its slide.
 *
 * @param slideNumber slide number from 1, as shown in PowerPoint
 */
public record NamedShape(int slideNumber, XSLFShape shape) {

    public String name() {
        return shape.getShapeName();
    }

    /** Readable kind of the shape for messages and the shape list (F2). */
    public String kind() {
        return ShapeIndex.kindOf(shape);
    }
}
