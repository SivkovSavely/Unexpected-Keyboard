package juloo.keyboard2.suggestions;

import java.io.StringReader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Paths;
import juloo.keyboard2.KeyboardData;
import org.junit.Test;
import org.kxml2.io.KXmlParser;
import org.xmlpull.v1.XmlPullParser;
import static org.junit.Assert.*;

public class KeyGeometryTest
{
  private static KeyboardData parse(String xml) throws Exception
  {
    // Supply a JVM parser to the package-private production entry point.
    KXmlParser parser = new KXmlParser();
    parser.setInput(new StringReader(xml));
    Method parse = KeyboardData.class.getDeclaredMethod("parse_keyboard",
        XmlPullParser.class, boolean.class);
    parse.setAccessible(true);
    return (KeyboardData)parse.invoke(null, parser, true);
  }

  private static KeyGeometry shipped(String name) throws Exception
  {
    KeyboardData layout = parse(new String(Files.readAllBytes(
        Paths.get("srcs/layouts/" + name + ".xml")), "UTF-8"));
    KXmlParser bottom = new KXmlParser();
    bottom.setInput(new StringReader(new String(Files.readAllBytes(
        Paths.get("res/xml/bottom_row.xml")), "UTF-8")));
    bottom.nextTag();
    assertTrue(layout.bottom_row);
    layout = layout.insert_row(KeyboardData.Row.parse(bottom), layout.rows.size());
    return KeyGeometry.from(layout, 90, 125);
  }

  @Test public void shippedLayouts() throws Exception
  {
    KeyGeometry ru = shipped("cyrl_jcuken_ru");
    assertTrue(ru.substitution('л', 'т') < ru.substitution('с', 'ш'));
    for (char c : "имт".toCharArray())
      assertTrue(ru.spaceCost(c) >= .5 && ru.spaceCost(c) <= 1);
    assertEquals(Double.POSITIVE_INFINITY, ru.spaceCost('л'), 0);
    KeyGeometry us = shipped("latn_qwerty_us");
    assertTrue(us.spaceCost('v') <= 1);
    assertTrue(us.spaceCost('b') <= 1);
    assertEquals(Double.POSITIVE_INFINITY, us.spaceCost('g'), 0);
    assertTrue(us.substitution('q', 'a') < us.substitution('q', 'p'));
  }

  @Test public void layoutChangesReversePreference() throws Exception
  {
    KeyGeometry first = KeyGeometry.from(parse("<keyboard><row><key c='a'/>"
        + "<key c='b'/><key shift='3' c='c'/></row></keyboard>"), 50, 50);
    KeyGeometry second = KeyGeometry.from(parse("<keyboard><row><key c='a'/>"
        + "<key c='c'/><key shift='3' c='b'/></row></keyboard>"), 50, 50);
    assertTrue(first.substitution('a', 'b') < first.substitution('a', 'c'));
    assertTrue(second.substitution('a', 'b') > second.substitution('a', 'c'));
    assertEquals(1, first.substitution('a', 'Ω'), 0);
    assertEquals(Double.POSITIVE_INFINITY, first.spaceCost('a'), 0);
  }

  @Test public void physicalCentersAndAspectRatio() throws Exception
  {
    // Centers relative to a: b=(2,0), c=(0,2), d=(1,2).
    KeyboardData layout = parse("<keyboard><row height='2'><key c='a' width='2'/>"
        + "<key shift='.5' c='b'/></row><row shift='.5'><key shift='.5' c='c'/>"
        + "<key c='d'/></row></keyboard>");
    KeyGeometry square = KeyGeometry.from(layout, 50, 50);
    assertEquals(square.substitution('a', 'b'), square.substitution('a', 'c'), 1e-6);
    assertTrue(square.substitution('a', 'c') < square.substitution('a', 'd'));
    KeyGeometry tall = KeyGeometry.from(layout, 50, 75);
    assertTrue(tall.substitution('a', 'b') < tall.substitution('a', 'c'));
    assertEquals(tall.substitution('a', 'd'),
        KeyGeometry.from(layout, 150, 225).substitution('a', 'd'), 1e-6);
  }

  @Test public void shiftedAndRepeatedLettersUseClosestCenter() throws Exception
  {
    KeyboardData layout = parse("<keyboard><modmap><shift a='1' b='Ж'/></modmap>"
        + "<row><key c='A' n='z'/><key shift='5' c='1'/><key c='a'/>"
        + "<key c='action'/></row></keyboard>");
    KeyGeometry g = KeyGeometry.from(layout, 40, 60);
    assertArrayEquals(new int[]{'a', 'ж'}, g.letters());
    assertTrue(g.substitution('A', 'Ж') >= .45 && g.substitution('A', 'Ж') < 1);
    assertEquals(1, g.substitution('a', 'z'), 0);
  }

  @Test public void spaceFollowsWideKeyAndAdjacentLetters() throws Exception
  {
    String rows = "<row><key c='x'/><key c='y' shift='2'/><key c='z'/></row>"
        + "<row><key c='space' shift='1' width='3'/></row>";
    KeyboardData layout = parse("<keyboard>" + rows + "</keyboard>");
    KeyGeometry g = KeyGeometry.from(layout, 40, 60);
    assertTrue(g.spaceCost('x') <= 1 && g.spaceCost('z') <= 1);
    assertTrue(g.spaceCost('y') < g.spaceCost('z'));
    assertEquals(g.spaceCost('x'), KeyGeometry.from(layout, 80, 120).spaceCost('x'), 1e-6);
    KeyGeometry moved = KeyGeometry.from(parse("<keyboard><row><key c='y'/></row>"
        + rows.replace("'y'", "'w'") + "</keyboard>"), 40, 60);
    assertEquals(Double.POSITIVE_INFINITY, moved.spaceCost('y'), 0);
    assertTrue(moved.spaceCost('w') <= 1);
    KeyGeometry narrow = KeyGeometry.from(parse("<keyboard>"
        + rows.replace("width='3'", "width='1'") + "</keyboard>"), 40, 60);
    assertEquals(Double.POSITIVE_INFINITY, narrow.spaceCost('x'), 0);
  }
}
