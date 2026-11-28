package juloo.keyboard2;

import static org.junit.Assert.*;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;
import org.kxml2.io.KXmlParser;
import org.junit.Test;
import org.w3c.dom.Element;

public class LayoutEditorDraftTest
{
  private static final String SOURCE = "<!-- starter -->\n<keyboard name=\"Original\">"
    + "<row><key key0=\"a\" future=\"kept\"><!-- alternatives -->"
    + "<hold value=\"A\"/><hold value=\"copy\"/></key><key c=\"b\"/></row></keyboard>";

  private LayoutEditorDraft draft(String source)
  {
    return new LayoutEditorDraft(KXmlParser::new, source, null);
  }

  @Test public void structuredEditPreservesAliasesCommentsAndUnknownAttributes()
  {
    LayoutEditorDraft draft = draft(SOURCE);
    assertEquals(SOURCE, draft.source);
    Element key = LayoutEditorDraft.children(LayoutEditorDraft.children(draft.root(), "row")
        .get(0), "key").get(0);
    assertEquals("key0", LayoutEditorDraft.slotAttribute(key, 0));
    key.setAttribute(LayoutEditorDraft.slotAttribute(key, 0), "x");
    Element second = LayoutEditorDraft.children(key, "hold").get(1);
    LayoutEditorDraft.move(second, LayoutEditorDraft.children(key, "hold"), -1);
    draft.changed();
    assertNull(draft.error);
    assertTrue(draft.source.contains("<!-- starter -->"));
    assertTrue(draft.source.contains("<!-- alternatives -->"));
    assertTrue(draft.source.contains("future=\"kept\""));
    assertTrue(draft.source.contains("key0=\"x\""));
    KeyboardData.Key preview = draft.preview.rows.get(0).keys.get(0);
    assertEquals(KeyValue.getKeyByName("x"), preview.keys[0]);
    assertEquals(KeyValue.getKeyByName("copy"), preview.hold.get(0));
  }

  @Test public void badEditsKeepLastValidPreviewAcrossRestoration()
  {
    LayoutEditorDraft draft = draft(SOURCE);
    draft.replaceSource("<keyboard>");
    assertNotNull(draft.error);
    assertNull(draft.root());
    LayoutEditorDraft restored = new LayoutEditorDraft(KXmlParser::new, draft.source, draft.validSource);
    assertEquals("Original", restored.preview.name);
    assertNotNull(restored.error);
    restored.replaceSource(SOURCE.replace("Original", "Fixed"));
    assertNull(restored.error);
    assertEquals("Fixed", restored.preview.name);
  }

  @Test public void validatedXmlIsReadyToSaveWithoutLeadingBom()
  {
    LayoutEditorDraft draft = draft("\uFEFF" + SOURCE);
    assertNull(draft.error);
    assertEquals(SOURCE, draft.validSource);
  }

  @Test public void legacySourceCannotBeSavedUntilShortEnoughAndValid()
  {
    String atLimit = SOURCE + " ".repeat(LayoutEditorDraft.MAX_LENGTH - SOURCE.length());
    String original = "\uFEFF" + atLimit;
    LayoutEditorDraft draft = draft(original);
    assertSame(original, draft.source);
    assertNotNull(draft.error);
    assertNull(draft.validSource);

    draft.replaceSource("<keyboard>");
    assertNotNull(draft.error);
    assertNull(draft.validSource);

    draft.replaceSource(atLimit);
    assertNull(draft.error);
    assertEquals(atLimit, draft.validSource);
  }

  @Test public void legacySourceCanBeShortenedInStepsWithoutAllowingOversizedEditsElsewhere()
  {
    assertTrue(LayoutEditorDraft.allowsSourceEdit(125_000, 124_000));
    assertTrue(LayoutEditorDraft.allowsSourceEdit(124_000, 120_000));
    assertFalse(LayoutEditorDraft.allowsSourceEdit(124_000, 124_001));
    assertFalse(LayoutEditorDraft.allowsSourceEdit(120_000, 120_001));
  }

  @Test public void oversizedVisualEditLeavesThePreviousDraftIntact()
  {
    LayoutEditorDraft draft = draft(SOURCE);
    draft.root().setAttribute("name", "x".repeat(LayoutEditorDraft.MAX_LENGTH));
    draft.changed();
    assertEquals(SOURCE, draft.source);
    assertEquals("Original", draft.root().getAttribute("name"));
    assertNull(draft.error);
  }

  @Test public void builtInCloneUsesCompiledAttributeValuesWithoutLosingComments() throws Exception
  {
    String raw = "<keyboard><!-- keep --><row><key c='\\@' nw='\\#' ne='\\?' sw='\\\\'"
        + " se='\\&apos;' e='&quot;' n='1'><hold value='\\?'/></key></row></keyboard>";
    // Values exposed by the compiled XML, not Android escape syntax or raw attribute text.
    KXmlParser compiled = new KXmlParser();
    compiled.setInput(new StringReader("<keyboard><row><key n='1' c='@' nw='#' ne='?' sw='\\'"
        + " se='&apos;' e='&quot;'><hold value='?'/></key></row></keyboard>"));
    LayoutEditorDraft clone = draft(LayoutEditorDraft.cloneBuiltIn(raw, compiled));
    assertNull(clone.error);
    assertTrue(clone.source.contains("<!-- keep -->"));
    KeyboardData.Key key = clone.preview.rows.get(0).keys.get(0);
    assertEquals(KeyValue.getKeyByName("@"), key.keys[0]);
    assertEquals(KeyValue.getKeyByName("#"), key.keys[1]);
    assertEquals(KeyValue.getKeyByName("?"), key.keys[2]);
    assertEquals(KeyValue.getKeyByName("\\"), key.keys[3]);
    assertEquals(KeyValue.getKeyByName("'"), key.keys[4]);
    assertEquals(KeyValue.getKeyByName("\""), key.keys[6]);
    assertEquals(KeyValue.getKeyByName("1"), key.keys[7]);
    assertEquals(KeyValue.getKeyByName("?"), key.hold.get(0));
    assertEquals(KeyValue.getKeyByName("\\@"), draft(raw).preview.rows.get(0).keys.get(0).keys[0]);
  }

  @Test public void rejectsDtdTrailingMarkupAndNonfiniteGeometry()
  {
    LayoutEditorDraft draft = draft(SOURCE);
    for (String bad : new String[] {
        "<!DOCTYPE keyboard [<!ENTITY ext SYSTEM 'file:///not-readable'>]>"
          + "<keyboard><row><key c='&ext;'/></row></keyboard>",
        SOURCE + "<extra/>", SOURCE.replace("<row>", "<row height='NaN'>"),
        SOURCE.replace("value=\"A\"", "value=\"\"") })
    {
      draft.replaceSource(bad);
      assertNotNull(bad, draft.error);
      assertEquals(SOURCE, draft.validSource);
    }
  }

  @Test public void everyBuiltInSourceIsValidWithoutRewritingIt() throws Exception
  {
    try (Stream<Path> files = Files.list(Paths.get("srcs/layouts")))
    {
      for (Path path : (Iterable<Path>)files.filter(p -> p.toString().endsWith(".xml"))::iterator)
      {
        String source = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        LayoutEditorDraft draft = draft(source);
        assertNull(path + ": " + draft.error, draft.error);
        assertSame(source, draft.source);
      }
    }
  }

  @Test public void explicitModmapDoesNotUseOrChangeGlobalMap()
  {
    KeyValue a = KeyValue.getKeyByName("a");
    KeyValue b = KeyValue.getKeyByName("b");
    KeyValue c = KeyValue.getKeyByName("c");
    Modmap global = new Modmap(), local = new Modmap();
    global.add(Modmap.M.Shift, a, b);
    local.add(Modmap.M.Shift, a, c);
    Pointers.Modifiers shift = Pointers.Modifiers.EMPTY.with_extra_mod(KeyValue.getKeyByName("shift"));
    KeyModifier.set_modmap(global);
    try
    {
      assertEquals(c, KeyModifier.modify(a, shift, local));
      assertEquals(KeyValue.getKeyByName("A"), KeyModifier.modify(a, shift, null));
      assertEquals(b, KeyModifier.modify(a, shift));
    }
    finally { KeyModifier.set_modmap(null); }
  }
}
