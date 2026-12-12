package juloo.keyboard2;

import android.app.AlertDialog;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.List;

final class LayoutEditorKeys
{
  static final String[] NAMES = (
      "shift capslock backspace delete enter space tab esc ctrl alt fn meta compose config " +
      "copy cut paste pasteAsPlainText selectAll undo redo delete_word forward_delete_word " +
      "selection_cancel shareText replaceText textAssist autofill insert menu scroll_lock " +
      "up left down right home end page_up page_down cursor_left cursor_right cursor_up cursor_down " +
      "selection_cursor_left selection_cursor_right f1 f2 f3 f4 f5 f6 f7 f8 f9 f10 f11 f12 " +
      "switch_forward switch_backward switch_text switch_numeric switch_symbol_palette_secondary " +
      "switch_greekmath switch_emoji switch_back_emoji switch_clipboard switch_back_clipboard " +
      "change_method change_method_prev change_method_next hide_self action voice_typing voice_typing_chooser " +
      "change_dictionary complete_first complete_second complete_third complete_emoji " +
      "superscript subscript ordinal arrows box accent_small_caps " +
      "accent_aigu accent_bar accent_arrow_right accent_breve accent_caron accent_cedille " +
      "accent_circonflexe accent_dot_above accent_dot_below accent_double_aigu accent_double_grave " +
      "accent_grave accent_hook_above accent_horn accent_macron accent_ogonek accent_ring " +
      "accent_slash accent_tilde accent_trema combining_aigu combining_arrow_right combining_bar " +
      "combining_breve combining_caron combining_cedille combining_circonflexe combining_dot_above " +
      "combining_dot_below combining_double_aigu combining_grave combining_hook_above combining_horn " +
      "combining_inverted_breve combining_macron combining_ogonek combining_ring combining_slash " +
      "combining_tilde combining_trema combining_vertical_tilde combining_pokrytie combining_slavonic_psili " +
      "combining_slavonic_dasia combining_payerok combining_titlo combining_vzmet combining_kavyka " +
      "combining_palatalization combining_arabic_v combining_arabic_inverted_v combining_shaddah " +
      "combining_sukun combining_fatha combining_dammah combining_kasra combining_hamza_above " +
      "combining_hamza_below combining_alef_above combining_alef_below combining_fathatan " +
      "combining_kasratan combining_dammatan qamats patah sheva dagesh hiriq segol tsere holam " +
      "qubuts hataf_patah hataf_qamats hataf_segol shindot sindot geresh gershayim maqaf rafe ole meteg " +
      "\\n \\t nbsp nnbsp lrm rlm zwj zwnj halfspace b( b) b[ b] b{ b} blt bgt compose_cancel removed " +
      "f11_placeholder f12_placeholder shindot_placeholder sindot_placeholder ole_placeholder meteg_placeholder"
      ).split(" ");

  static void show(LayoutEditorActivity activity, EditText input)
  {
    List<String> labels = new ArrayList<>();
    for (String name : NAMES)
    {
      String label = name.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2");
      labels.add(name.equals("capslock") ? "Caps Lock" : Character.toUpperCase(label.charAt(0)) + label.substring(1));
    }
    String value = input.getText().toString();
    String toggle = circle(value);
    if (toggle != null)
      labels.add(0, activity.getString(value.startsWith("◌") ? R.string.layout_editor_no_circle : R.string.layout_editor_circle));
    new AlertDialog.Builder(activity).setTitle(R.string.layout_editor_special)
        .setItems(labels.toArray(new String[0]), (dialog, i) -> {
          input.setText(toggle == null ? NAMES[i] : i == 0 ? toggle : NAMES[i - 1]);
          input.setSelection(input.length());
        }).setNegativeButton(android.R.string.cancel, null).show();
  }

  // Use the existing symbol:action syntax, so the circle never enters the payload.
  private static String circle(String value)
  {
    if (value.startsWith("◌") && value.contains(":"))
    {
      String raw = value.substring(value.indexOf(':') + 1);
      if (value.equals("◌" + raw + ":" + raw)) return raw;
    }
    if (value.length() != 1 || !Character.isLetter(value.charAt(0))) return null;
    return "◌" + value + ":" + value;
  }
}
