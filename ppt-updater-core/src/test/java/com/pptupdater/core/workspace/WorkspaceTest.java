package com.pptupdater.core.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceTest {

    private static final Path TEMPLATE = Path.of("..", "examples", "Monatsreport_Template.pptx");

    @TempDir
    Path dir;

    private Workspace ws;

    @BeforeEach
    void open() throws Exception {
        ws = Workspace.open(dir.resolve("arbeit"));
    }

    @Test
    void createsDirectoryStructure() {
        assertThat(ws.presentationsDir()).isDirectory();
        assertThat(ws.templatesDir()).isDirectory();
        assertThat(ws.outputDir()).isDirectory();
    }

    @Test
    void dataSourcesRoundTripAndEmptyWhenMissing() throws Exception {
        assertThat(ws.loadDataSources().datasources()).isEmpty();
        var ds = new DataSourcesConfig(List.of(new DataSourceConfig("db", "Test", "jdbc:h2:mem:x", "sa", "PW", null)));
        ws.saveDataSources(ds);
        assertThat(ws.loadDataSources()).isEqualTo(ds.withBaseDir(ws.root().toAbsolutePath())
                .withLibrary(com.pptupdater.core.library.QueryLibrary.of(
                        com.pptupdater.core.library.LibrariesConfig.DEFAULT, ws.root().toAbsolutePath())));
        assertThat(Files.readString(ws.dataSourcesFile())).doesNotContain("null").doesNotContain("queryTimeout")
                .as("Ordner wird nicht gespeichert").doesNotContain("baseDir");
    }

    @Test
    void createsPresentationWithTemplateCopyAndDefaults() throws Exception {
        String id = ws.createPresentation("Monatsreport Fonds Ö", TEMPLATE);

        assertThat(id).isEqualTo("monatsreport-fonds-oe");
        var p = ws.loadPresentation(id);
        assertThat(p.config().name()).isEqualTo("Monatsreport Fonds Ö");
        assertThat(p.config().template()).isEqualTo("../vorlagen/Monatsreport_Template.pptx");
        assertThat(p.templatePath()).isEqualTo(ws.templatesDir().resolve("Monatsreport_Template.pptx"));
        assertThat(p.templatePath()).hasSameBinaryContentAs(TEMPLATE);
        assertThat(p.config().output()).isEqualTo("Monatsreport_Fonds_Ö_{stichtag}.pptx");
        assertThat(p.config().parameters()).containsEntry("stichtag", ParameterType.DATE);

        assertThat(ws.createPresentation("Monatsreport Fonds Ö", TEMPLATE)).isEqualTo("monatsreport-fonds-oe-2");
        assertThat(ws.templatesDir()).isDirectoryContaining("glob:**/Monatsreport_Template.pptx");
        try (var files = Files.list(ws.templatesDir())) {
            assertThat(files).as("gleiche Vorlage nur einmal kopiert").hasSize(1);
        }
    }

    @Test
    void differentTemplateWithSameNameGetsNewName() throws Exception {
        ws.importTemplate(TEMPLATE);
        Path other = Files.write(dir.resolve("Monatsreport_Template.pptx"), new byte[] {1, 2, 3});
        assertThat(ws.importTemplate(other).getFileName().toString()).isEqualTo("Monatsreport_Template_2.pptx");
    }

    @Test
    void listsPresentationsSortedAndReportsBrokenFiles() throws Exception {
        ws.createPresentation("Zeta", TEMPLATE);
        ws.createPresentation("alpha", TEMPLATE);
        Files.writeString(ws.presentationsDir().resolve("kaputt.json"), "{ \"name\": ");
        Files.writeString(ws.presentationsDir().resolve("notiz.txt"), "ignorieren");

        var entries = ws.presentations();

        assertThat(entries).extracting(PresentationEntry::displayName).containsExactly("alpha", "kaputt", "Zeta");
        var broken = entries.get(1);
        assertThat(broken.isValid()).isFalse();
        assertThat(broken.error()).contains("Ungültiges JSON");
    }

    @Test
    void savesPresentationWithoutEmptyFields() throws Exception {
        String id = ws.createPresentation("P", TEMPLATE);
        var c = ws.loadPresentation(id).config();
        ws.savePresentation(id, new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), List.of(
                new BindingConfig("txt", BindingType.TEXT, null, null, null, null, null, false),
                new BindingConfig("kommentar", BindingType.TEXT, null, null, null, null, null, true))));

        String json = Files.readString(ws.presentationFile(id));
        assertThat(json).doesNotContain("null").doesNotContain("\"columns\"").doesNotContain("\"manual\" : false")
                .contains("\"manual\" : true");
        assertThat(ws.loadPresentation(id).config().bindings()).hasSize(2);
    }

    @Test
    void duplicatesAndDeletes() throws Exception {
        String id = ws.createPresentation("Original", TEMPLATE);
        String copy = ws.duplicatePresentation(id, "Kopie");
        assertThat(ws.loadPresentation(copy).config().name()).isEqualTo("Kopie");
        assertThat(ws.loadPresentation(copy).templatePath()).isEqualTo(ws.loadPresentation(id).templatePath());

        ws.deletePresentation(id);
        assertThat(ws.presentations()).extracting(PresentationEntry::id).containsExactly("kopie");
        assertThat(ws.templatesDir().resolve("Monatsreport_Template.pptx")).as("Vorlage bleibt").exists();
    }

    @Test
    void findsUsagesAndRenamesReferences() throws Exception {
        String a = ws.createPresentation("A", TEMPLATE);
        String b = ws.createPresentation("B", TEMPLATE);
        for (String id : List.of(a, b)) {
            var c = ws.loadPresentation(id).config();
            ws.savePresentation(id, new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(),
                    List.of(new BindingConfig("t", BindingType.TEXT, id.equals(a) ? "alt" : "andere", "SELECT 1",
                            null, null, null, false))));
        }

        assertThat(ws.usages("alt")).containsExactly("A");
        assertThat(ws.usages("unbenutzt")).isEmpty();

        assertThat(ws.renameDataSourceReferences("alt", "neu")).isEqualTo(1);
        assertThat(ws.loadPresentation(a).config().bindings().getFirst().source()).isEqualTo("neu");
        assertThat(ws.loadPresentation(b).config().bindings().getFirst().source()).isEqualTo("andere");
        assertThat(ws.usages("alt")).isEmpty();
    }

    @Test
    void findsShapeUsagesAndRenamesShapeReferencesOfSameTemplate() throws Exception {
        String a = ws.createPresentation("A", TEMPLATE);
        String b = ws.createPresentation("B", TEMPLATE);
        Path other = Files.copy(TEMPLATE, dir.resolve("Andere.pptx"));
        String c = ws.createPresentation("C", other);
        for (String id : List.of(a, b, c)) {
            var config = ws.loadPresentation(id).config();
            ws.savePresentation(id, config.withBindings(List.of(
                    new BindingConfig("txt_fondsname", BindingType.TEXT, "db", "SELECT 1", null, null, null, false),
                    new BindingConfig("txt_fondsname", BindingType.SLIDE, "db", "SELECT 1", null, null, null, false),
                    new BindingConfig("txt_stichtag", BindingType.TEXT, "db", "SELECT 1", null, null, null, false))));
        }
        Path template = ws.loadPresentation(a).templatePath();
        assertThat(ws.loadPresentation(b).templatePath()).isEqualTo(template);
        assertThat(ws.loadPresentation(c).templatePath()).isNotEqualTo(template);

        assertThat(ws.shapeUsages(template, "txt_fondsname")).containsExactly("A", "B");
        assertThat(ws.shapeUsages(template, "unbenutzt")).isEmpty();

        assertThat(ws.renameShapeReferences(template, "txt_fondsname", "txt_fonds")).isEqualTo(2);
        for (String id : List.of(a, b)) {
            assertThat(ws.loadPresentation(id).config().bindings()).extracting(BindingConfig::shape)
                    .containsExactly("txt_fonds", "txt_fonds", "txt_stichtag");
        }
        assertThat(ws.loadPresentation(c).config().bindings()).extracting(BindingConfig::shape)
                .containsExactly("txt_fondsname", "txt_fondsname", "txt_stichtag");
    }

    @Test
    void findsLibraryUsagesAndRenamesLibraryReferences() throws Exception {
        Path libDir = ws.root().resolve(Workspace.LIBRARY_DIR);
        Files.createDirectories(libDir.resolve("fonds"));
        Files.writeString(libDir.resolve("fonds/name.sql"), """
                -- @title.de Name
                -- @title.en Name
                -- @param fonds string ISIN | ISIN
                SELECT name FROM fonds WHERE isin = :fonds
                """);
        var library = ws.loadDataSources().library();
        var query = library.find("fonds/name").query();
        String a = ws.createPresentation("A", TEMPLATE);
        var c = ws.loadPresentation(a).config();
        ws.savePresentation(a, new PresentationConfig(c.name(), c.template(), c.output(), c.parameters(), List.of(
                new BindingConfig("kurz", BindingType.TEXT, null, null, null, null, null, false)
                        .withQuery(null, null, "fonds/name", java.util.Map.of("fonds", ":isin")),
                new BindingConfig("voll", BindingType.TEXT, null, null, null, null, null, false)
                        .withQuery(null, null, "bibliothek:fonds/name", null),
                new BindingConfig("anders", BindingType.TEXT, "db", "SELECT 1", null, null, null, false))));

        assertThat(ws.libraryUsages(library, query)).extracting(Workspace.LibraryUsage::element)
                .containsExactly("Binding 'kurz'", "Binding 'voll'");

        assertThat(ws.renameLibraryReferences(library, query, "fonds/bezeichnung")).isEqualTo(1);
        var bindings = ws.loadPresentation(a).config().bindings();
        assertThat(bindings).extracting(BindingConfig::libraryQuery)
                .containsExactly("fonds/bezeichnung", "fonds/bezeichnung", null);
        assertThat(bindings.getFirst().arguments()).containsEntry("fonds", ":isin");

        Workspace.deleteLibraryQuery(library.libraries().getFirst(), query);
        assertThat(libDir.resolve("fonds")).doesNotExist();
        assertThat(libDir).isDirectory();
    }

    @Test
    void rejectsPathTraversalInId() {
        assertThatThrownBy(() -> ws.presentationFile("../datasources")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void slugs() {
        assertThat(Workspace.slug("  Größe & Maß – Q3/2026 ")).isEqualTo("groesse-mass-q3-2026");
        assertThat(Workspace.slug("Café")).isEqualTo("cafe");
        assertThat(Workspace.slug("***")).isEqualTo("praesentation");
    }
}
