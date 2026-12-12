package juloo.keyboard2;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 33)
public class LayoutEditorFormsTest
{
  private LayoutEditorActivity editor;

  @Before public void open()
  {
    Intent intent = new Intent().putExtra("xml", "<keyboard><row><key c='x' nw='loc y' n='Long:enter'/></row></keyboard>");
    editor = Robolectric.buildActivity(LayoutEditorActivity.class, intent).setup().get();
  }

  private void collect(View view, List<TextView> result)
  {
    if (view instanceof TextView) result.add((TextView)view);
    if (view instanceof ViewGroup)
    {
      ViewGroup group = (ViewGroup)view;
      for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), result);
    }
  }

  private List<TextView> views()
  {
    List<TextView> result = new ArrayList<>();
    collect(editor.findViewById(android.R.id.content), result);
    return result;
  }

  private TextView named(String text)
  {
    for (TextView v : views())
      if (text.contentEquals(v.getText()) || text.equals(v.getContentDescription())) return v;
    throw new AssertionError(text);
  }

  private EditText field(String label)
  {
    TextView view = named(label);
    return view instanceof EditText ? (EditText)view : editor.findViewById(view.getLabelFor());
  }

  @Test public void addKeyKeepsTheSameFieldReadyForTyping()
  {
    for (String label : new String[]{"Center (tap)", "Swipe up-left", "Width"})
    {
      assertTrue(field(label).requestFocus());
      named("Add key").performClick();
      EditText next = field(label);
      assertTrue(label, next.hasFocus());
      assertEquals(0, next.getSelectionStart());
      assertEquals(next.length(), next.getSelectionEnd());
    }
  }

  @Test public void counterclockwiseFieldsKeepTheirXmlBindings()
  {
    List<TextView> all = views();
    int last = -1;
    for (String name : new String[]{"Center (tap)", "Swipe up", "Swipe up-left", "Swipe left",
        "Swipe down-left", "Swipe down", "Swipe down-right", "Swipe right", "Swipe up-right",
        "Counterclockwise circle", "Width", "Gap left of the key", "Indication (display only)"})
    {
      int position = all.indexOf(field(name));
      assertTrue(name, position > last);
      last = position;
    }
    assertEquals("y", field("Swipe up-left").getText().toString());
  }

  @Test public void pickerUpdatesOnlyTheChosenLocalizedField()
  {
    named("Special keys: Swipe up-left").performClick();
    ListView list = ShadowAlertDialog.getLatestAlertDialog().getListView();
    for (int i = 0; i < list.getCount(); i++)
      if (list.getItemAtPosition(i).toString().equals("Caps Lock"))
        list.performItemClick(null, i, i);
    assertEquals("capslock", field("Swipe up-left").getText().toString());
    assertEquals("x", field("Center (tap)").getText().toString());
    named("XML").performClick();
    for (TextView v : views()) if (v instanceof EditText && v.getText().toString().contains("loc capslock")) return;
    fail("Lost locale flag");
  }

  @Test public void combiningMarksGetADisplayBaseOnly()
  {
    for (String marks : new String[]{"\u0301", "\u0325\u0301", "\u20dd", "\ud834\udd65"})
    {
      KeyValue key = KeyValue.getKeyByName(marks);
      assertEquals("◌" + marks, key.displayLabel());
      assertEquals(marks, key.getString());
    }
    assertEquals("a\u0301", KeyValue.getKeyByName("a\u0301").displayLabel());
    assertEquals('\u0301', KeyValue.getKeyByName("\u0301").getChar());
  }

  @Test public void displayOverridesNeverBecomeTypedText()
  {
    KeyboardData layout = KeyboardData.load_string("<keyboard name='IPA'><row>"
        + "<key c='space' display0='Pause' n='ts' display7='t:s' nw='ᶭ' display1='◌ᶭ'/>"
        + "</row></keyboard>");
    KeyValue[] keys = layout.rows.get(0).keys.get(0).keys;
    assertNull(layout.spacebar_label(keys[0], true));
    assertEquals("Pause", keys[0].displayLabel());
    assertEquals(KeyValue.getKeyByName("space"), keys[0]);
    assertEquals("t:s", keys[7].displayLabel());
    assertEquals("ts", keys[7].getString());
    assertEquals("◌ᶭ", keys[1].displayLabel());
    assertEquals('ᶭ', keys[1].getChar());
    assertEquals("◌ᶭ", keys[1].withChar('A').displayLabel());
    assertEquals("◌ᶭ", keys[1].withKeyevent(29).displayLabel());
  }

  @Test public void existingLabelCanBeChangedAndRemovedWithoutChangingTheAction()
  {
    assertEquals("enter", field("Swipe up").getText().toString());
    EditText display = field("Display (optional): Swipe up");
    assertEquals("Long", display.getText().toString());
    display.setText("Return");
    assertEquals("enter", field("Swipe up").getText().toString());
    display.setText("");
    named("XML").performClick();
    for (TextView v : views()) if (v instanceof EditText && v.getText().toString().contains("n=\"enter\"")) return;
    fail("Expected unlabeled Enter");
  }

  @Test public void ipaCircleOnlyChangesTheLegend()
  {
    EditText input = field("Center (tap)");
    input.setText("ᶭ");
    named("Special keys: Center (tap)").performClick();
    ListView list = ShadowAlertDialog.getLatestAlertDialog().getListView();
    list.performItemClick(null, 0, 0);
    assertEquals("ᶭ", input.getText().toString());
    assertEquals("◌ᶭ", field("Display (optional): Center (tap)").getText().toString());
    assertTrue(java.util.Arrays.asList(LayoutEditorKeys.NAMES).containsAll(java.util.Arrays.asList("\\n", "\\t")));
    assertEquals("◌\u0301", KeyValue.getKeyByName("\u0301:enter").displayLabel());
    for (String name : LayoutEditorKeys.NAMES) assertNotNull(name, KeyValue.getSpecialKeyByName(name));
  }
}
