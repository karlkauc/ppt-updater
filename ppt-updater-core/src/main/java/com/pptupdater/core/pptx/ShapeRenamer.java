package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.io.AtomicFiles;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.xml.namespace.QName;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.xmlbeans.XmlCursor;

/**
 * Benennt Shapes der Vorlage um, wie im Auswahlbereich von PowerPoint (Name in {@code p:cNvPr}). Die Vorlage wird
 * atomar überschrieben; eine {@code .potx} bleibt eine Vorlage.
 */
public final class ShapeRenamer {

    private ShapeRenamer() {
    }

    /** Ergebnis: Folien, auf denen umbenannt wurde. */
    public record Result(String oldName, String newName, List<Integer> slides) {

        public Result {
            slides = List.copyOf(slides);
        }
    }

    /**
     * Benennt ein Shape um.
     *
     * @param template  Vorlage ({@code .pptx}/{@code .potx})
     * @param slide     Folie (ab 1), auf der das Shape ausgewählt wurde
     * @param oldName   bisheriger Name
     * @param newName   neuer Name (Leerraum am Rand wird entfernt)
     * @param allSlides {@code true}: alle Vorkommen des Namens auf allen Folien umbenennen (z. B. weil ein Binding
     *                  sie alle befüllt); sonst nur die auf {@code slide}
     * @throws IllegalArgumentException bei ungültigem Namen, unbekanntem Shape oder Namenskonflikt auf einer Folie
     * @throws IOException              wenn die Vorlage nicht lesbar ist oder nicht geschrieben werden kann (z. B.
     *                                  in PowerPoint geöffnet)
     */
    public static Result rename(Path template, int slide, String oldName, String newName, boolean allSlides)
            throws IOException {
        String name = newName == null ? "" : newName.strip();
        if (name.isEmpty()) {
            throw new IllegalArgumentException(tr("Der neue Name darf nicht leer sein"));
        }
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(tr("Der neue Name darf keine Steuerzeichen enthalten"));
        }
        checkNotOpen(template);
        XMLSlideShow show;
        try (InputStream in = Files.newInputStream(template)) {
            show = new XMLSlideShow(in);
        } catch (RuntimeException e) {
            throw new IOException(tr("Vorlage nicht lesbar: %s", e.getMessage()), e);
        }
        try (show) {
            ShapeIndex index = ShapeIndex.of(show);
            List<NamedShape> targets = index.all().getOrDefault(oldName, List.of()).stream()
                    .filter(s -> allSlides || s.slideNumber() == slide).toList();
            if (targets.isEmpty()) {
                throw new IllegalArgumentException(tr("Shape „%s“ gibt es auf Folie %d nicht", oldName, slide));
            }
            List<Integer> slides = targets.stream().map(NamedShape::slideNumber).distinct().toList();
            if (name.equals(oldName)) {
                return new Result(oldName, name, List.of());
            }
            for (NamedShape existing : index.all().getOrDefault(name, List.of())) {
                if (slides.contains(existing.slideNumber())) {
                    throw new IllegalArgumentException(tr("Auf Folie %d gibt es schon ein Shape „%s“",
                            existing.slideNumber(), name));
                }
            }
            targets.forEach(s -> setName(s.shape(), name));
            try {
                AtomicFiles.write(template, show::write);
            } catch (FileSystemException e) {
                throw new IOException(tr("Vorlage nicht gespeichert, sie ist gesperrt (in PowerPoint geöffnet?): %s",
                        template.getFileName()), e);
            }
            return new Result(oldName, name, slides);
        }
    }

    /** PowerPoint legt neben einer geöffneten Datei {@code ~$<Name>} an; dann nicht überschreiben. */
    private static void checkNotOpen(Path template) throws IOException {
        Path owner = template.resolveSibling("~$" + template.getFileName());
        if (Files.exists(owner)) {
            throw new IOException(tr("Die Vorlage ist in PowerPoint geöffnet. Bitte schließen und erneut versuchen: %s",
                    template.getFileName()));
        }
    }

    /** Setzt den Namen im ersten {@code p:cNvPr} des Shapes (bei sp, graphicFrame, grpSp, pic, cxnSp gleich). */
    static void setName(XSLFShape shape, String name) {
        try (XmlCursor cursor = shape.getXmlObject().newCursor()) {
            cursor.selectPath("declare namespace p='http://schemas.openxmlformats.org/presentationml/2006/main' "
                    + ".//p:cNvPr");
            if (!cursor.toNextSelection()) {
                throw new IllegalStateException(tr("Shape „%s“ hat keinen Namen im XML", shape.getShapeName()));
            }
            cursor.setAttributeText(new QName("name"), name);
        }
    }
}
