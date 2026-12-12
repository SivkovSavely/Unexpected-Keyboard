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

  private static KeyboardData.Key parseKey(String xml) throws Exception
  {
    KXmlParser p = parser(xml);
    p.nextTag();
    return KeyboardData.Key.parse(p);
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
        k.holdOptions(false, false, false, key("e"), v -> v));
  }

  @Test public void builtInFallbackIsOptInAndUsesOnlyOrdinarySwipeValues() throws Exception
  {
    KeyboardData.Key k = parseKey("<key c='e' nw='shift' ne='3' sw='copy' se='3' w='loc 1' e='4'/>");
    assertTrue(k.holdOptions(true, false, false, key("e"), v -> v).isEmpty());
    assertTrue(k.holdOptions(false, true, false, key("e"), v -> v).isEmpty());
    assertEquals(Arrays.asList(key("3"), key("4")), k.holdOptions(true, true, false, key("e"), v -> v));
  }

  @Test public void usAccentsAreGatedAndUseCapturedModifiers() throws Exception
  {
    String xml = new String(Files.readAllBytes(Paths.get("srcs/layouts/latn_qwerty_us.xml")), "UTF-8");
    KeyboardData layout = KeyboardData.parse_keyboard(parser(xml), true);
    KeyboardData.Key e = layout.rows.get(0).keys.get(2);
    assertTrue(e.holdOptions(layout.built_in, false, false, key("e"), v -> v).isEmpty());
    List<KeyValue> shifted = e.holdOptions(layout.built_in, true, false, key("E"),
        v -> KeyModifier.modify(v, KeyValue.Modifier.SHIFT));
    assertTrue(shifted.size() > 8);
    assertEquals(key("\u00c9"), shifted.get(0));
  }

  @Test public void allEightSwipesAppendAfterConfiguredChoices() throws Exception
  {
    KeyboardData.Key k = parseKey("<key c='e' nw='1' ne='2' sw='3' se='4' w='5' e='6' n='7' s='8'"
        + " anticircle='9'><hold value='copy'/><hold value='2'/><hold value='e'/></key>");
    List<KeyValue> swipes = Arrays.asList(key("1"), key("2"), key("3"), key("4"),
        key("5"), key("6"), key("7"), key("8"));
    List<KeyValue> combined = Arrays.asList(key("copy"), key("2"), key("1"), key("3"), key("4"),
        key("5"), key("6"), key("7"), key("8"));
    assertEquals(swipes, k.holdOptions(true, false, true, key("e"), v -> v));
    assertEquals(combined, k.holdOptions(true, true, true, key("e"), v -> v));
    assertEquals(combined, k.holdOptions(false, false, true, key("e"), v -> v));
  }

  @Test public void automaticSwipesUseTheRemainingLocalizedSlots() throws Exception
  {
    KeyboardData.Key k = parseKey("<key c='e' nw='loc 1' ne='loc 2' n='3'/>");
    KeyboardData.Key visible = new KeyboardData.MapKeyValues() {
      public KeyValue apply(KeyValue value, boolean localized)
      {
        return localized && value.equals(key("2")) ? null : value;
      }
    }.apply(k);
    assertEquals(Arrays.asList(key("1"), key("3")), visible.holdOptions(true, true, true, key("e"), v -> v));
    assertEquals(Arrays.asList(key("3")), visible.holdOptions(true, true, false, key("e"), v -> v));
  }

  @Test public void automaticSwipesSkipAlreadyAvailableTextRegardlessOfLabel() throws Exception
  {
    KeyboardData.Key k = parseKey("<key c='(' nw='b)' n=']' ne='b['><hold value='b{'/></key>");
    assertEquals(Arrays.asList(key("b{"), key("b[")),
        k.holdOptions(false, false, true, key("("), v -> v));
  }

  @Test public void automaticSwipesFilterAndDeduplicateResolvedOutputs() throws Exception
  {
    KeyboardData layout = KeyboardData.parse_keyboard(parser("<keyboard><row>"
        + "<key c='e' nw='copy' ne='x' s='y' w='z'/></row><modmap>"
        + "<shift a='copy' b='A'/><shift a='x' b='enter'/><shift a='y' b='A'/><shift a='z' b='E'/>"
        + "</modmap></keyboard>"), false);
    KeyboardData.Key k = layout.rows.get(0).keys.get(0);
    Pointers.Modifiers shift = Pointers.Modifiers.EMPTY.with_extra_mod(KeyValue.SHIFT);
    assertEquals(Arrays.asList(key("A")),
        k.holdOptions(false, false, true, key("E"), v -> KeyModifier.modify(v, shift, layout.modmap)));
  }

  @Test public void automaticSwipesRequireGraphicOutputNotJustAGraphicLabel() throws Exception
  {
    KeyboardData.Key k = parseKey("<key c='e' nw='\\t' ne='zwj' sw='nnbsp' se='&#xFE0F;'"
        + " w='combining_aigu' e='\uD83D\uDC69\u200D\uD83D\uDCBB' n='e&#x0301;'/>");
    k = k.withKeyValue(8, KeyValue.makeStringKey("a\nb"));
    assertEquals(Arrays.asList(key("combining_aigu"), key("\uD83D\uDC69\u200D\uD83D\uDCBB"), key("e\u0301")),
        k.holdOptions(false, false, true, key("e"), v -> v));
  }

  @Test public void automaticSwipesDoNotTakeOverLatchOrSliderKeys() throws Exception
  {
    for (String center : new String[] { "shift", "cursor_left" })
    {
      KeyboardData.Key k = parseKey("<key c='" + center + "' n='!'/>");
      assertTrue(k.holdOptions(false, false, true, key(center), v -> v).isEmpty());
    }
  }

  @Test(expected = Exception.class)
  public void missingValueIsRejected() throws Exception
  {
    KXmlParser p = parser("<key c='e'><hold/></key>");
    p.nextTag();
    KeyboardData.Key.parse(p);
  }
}
