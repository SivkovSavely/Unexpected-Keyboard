package juloo.keyboard2;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.kxml2.io.KXmlParser;
import static juloo.keyboard2.TestUtils.key;
import static org.junit.Assert.*;

public class HoldOptionsTest
{
  static KXmlParser parser(String xml) throws Exception
  {
    KXmlParser p = new KXmlParser();
    p.setInput(new StringReader(xml));
    return p;
  }

  @Test public void holdChildrenDoNotConsumeTheRestOfTheRow() throws Exception
  {
    KXmlParser p = parser("<row><key c='e'><hold value='é'/><hold value='è'/>"
        + "</key><key c='r'/></row>");
    p.nextTag();
    KeyboardData.Row row = KeyboardData.Row.parse(p);
    assertEquals(2, row.keys.size());
    assertEquals(KeyValue.getKeyByName("r"), row.keys.get(1).getKeyValue(0));
  }

  @Test public void explicitOptionsKeepOrderAndSyntaxAfterKeyTransformations() throws Exception
  {
    KeyboardData layout = KeyboardData.parse_keyboard(parser("<keyboard><row>"
        + "<key c='e' ne='3'><hold value='\u00e9'/><hold value='copy'/>"
        + "<hold value='\u00e8'/></key></row></keyboard>"), false);
    KeyboardData.Key k = layout.rows.get(0).keys.get(0)
        .withWidthAndShift(2, 1).scaleWidth(2).withKeyValue(2, key("9"));
    k = new KeyboardData.MapKeyValues() {
      public KeyValue apply(KeyValue value, boolean localized) { return value; }
    }.apply(k);
    assertEquals(Arrays.asList(key("\u00e9"), key("copy"), key("\u00e8")),
        k.holdOptions(false, false, key("e"), v -> v));
  }

  @Test public void builtInFallbackIsOptInAndUsesOnlyOrdinarySwipeValues() throws Exception
  {
    KXmlParser p = parser("<key c='e' nw='shift' ne='3' sw='copy' se='3' w='loc 1' e='4'/>");
    p.nextTag();
    KeyboardData.Key k = KeyboardData.Key.parse(p);
    assertTrue(k.holdOptions(true, false, key("e"), v -> v).isEmpty());
    assertTrue(k.holdOptions(false, true, key("e"), v -> v).isEmpty());
    assertEquals(Arrays.asList(key("3"), key("4")), k.holdOptions(true, true, key("e"), v -> v));
  }

  @Test public void usAccentsAreGatedAndUseCapturedModifiers() throws Exception
  {
    String xml = new String(Files.readAllBytes(Paths.get("srcs/layouts/latn_qwerty_us.xml")), "UTF-8");
    KeyboardData layout = KeyboardData.parse_keyboard(parser(xml), true);
    KeyboardData.Key e = layout.rows.get(0).keys.get(2);
    assertTrue(e.holdOptions(layout.built_in, false, key("e"), v -> v).isEmpty());
    List<KeyValue> shifted = e.holdOptions(layout.built_in, true, key("E"),
        v -> KeyModifier.modify(v, KeyValue.Modifier.SHIFT));
    assertTrue(shifted.size() > 8);
    assertEquals(key("\u00c9"), shifted.get(0));
  }

  @Test(expected = Exception.class)
  public void missingValueIsRejected() throws Exception
  {
    KXmlParser p = parser("<key c='e'><hold/></key>");
    p.nextTag();
    KeyboardData.Key.parse(p);
  }
}
