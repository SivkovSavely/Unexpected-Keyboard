package juloo.keyboard2;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Renders the draft, and routes Try gestures only to the editor's result label. */
final class LayoutEditorPreview extends View implements Pointers.IPointerEventHandler
{
  interface Listener
  {
    void selectKey(int row, int column);
    void showResult(KeyValue key);
  }

  private static final int[] X = {0, -1, 1, -1, 1, -1, 1, 0, 0};
  private static final int[] Y = {0, -1, -1, 1, 1, 0, 0, -1, 1};
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Typeface keyFont;
  private final Pointers pointers;
  private final Listener listener;
  private final SharedPreferences prefs;
  private final KeyboardData.Row bottom;
  private KeyboardData keyboard;
  private KeyboardData.Row appended;
  private boolean trying;
  private int selectedRow = -1, selectedKey = -1;
  private final float density;

  LayoutEditorPreview(Context context, Listener listener)
  {
    super(context);
    this.listener = listener;
    prefs = PreferenceManager.getDefaultSharedPreferences(context);
    density = getResources().getDisplayMetrics().density;
    keyFont = Typeface.createFromAsset(context.getAssets(), "special_font.ttf");
    pointers = new Pointers(this, 15 * density);
    KeyboardData.Row row = null;
    try { row = KeyboardData.load_row(getResources(), R.xml.bottom_row); }
    catch (Exception e) { Logs.exn("Layout editor bottom row", e); }
    bottom = row;
    setBackgroundColor(0xff20262f);
    setContentDescription(context.getString(R.string.layout_editor_preview));
    setClickable(true);
  }

  void show(KeyboardData data, boolean tryMode, int row, int key)
  {
    if (keyboard != data || trying != tryMode)
    {
      pointers.clear();
      keyboard = data;
      trying = tryMode;
      appended = data != null && data.bottom_row && bottom != null
        ? bottom.updateWidth(data.keysWidth) : null;
    }
    selectedRow = row;
    selectedKey = key;
    setImportantForAccessibility(trying ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    setFocusable(!trying);
    invalidate();
  }

  void cancelGestures() { pointers.clear(); invalidate(); }

  private int rowCount() { return keyboard.rows.size() + (appended == null ? 0 : 1); }
  private KeyboardData.Row row(int index)
  {
    return index < keyboard.rows.size() ? keyboard.rows.get(index) : appended;
  }

  void chooseTryKey()
  {
    if (!trying || keyboard == null)
      return;
    List<KeyboardData.Key> keys = new ArrayList<>();
    List<String> labels = new ArrayList<>();
    for (int r = 0; r < rowCount(); r++)
      for (int c = 0; c < row(r).keys.size(); c++)
      {
        KeyboardData.Key key = row(r).keys.get(c);
        KeyValue label = key.keys[0];
        for (int i = 1; label == null && i < key.keys.length; i++)
          label = key.keys[i];
        if (label == null)
          label = key.anticircle;
        if (label == null)
          continue;
        keys.add(key);
        labels.add(getContext().getString(R.string.layout_editor_try_key_position, r + 1, c + 1, valueLabel(label)));
      }
    if (keys.isEmpty())
      listener.showResult(null);
    else
      new AlertDialog.Builder(getContext()).setTitle(R.string.layout_editor_try_choose_key)
          .setItems(labels.toArray(new String[0]), (d, i) -> chooseTryAction(keys.get(i)))
          .setNegativeButton(android.R.string.cancel, null).show();
  }

  private void chooseTryAction(KeyboardData.Key key)
  {
    Pointers.Modifiers mods = pointers.getModifiers();
    List<KeyValue> values = new ArrayList<>();
    List<String> labels = new ArrayList<>();
    for (int i : LayoutEditorForms.FIELD_ORDER)
      addChoice(labels, values, getContext().getString(LayoutEditorForms.DIRECTIONS[i]), modifyKey(key.keys[i], mods));
    addChoice(labels, values, getContext().getString(R.string.layout_editor_anticircle), modifyKey(key.anticircle, mods));
    int holdStart = values.size(), n = 0;
    for (KeyValue value : holdOptions(key, modifyKey(key.keys[0], mods), mods))
      addChoice(labels, values, getContext().getString(R.string.layout_editor_try_hold_number, ++n), value);
    if (values.isEmpty())
    {
      listener.showResult(null);
      return;
    }
    new AlertDialog.Builder(getContext()).setTitle(R.string.layout_editor_try_choose_action)
        .setItems(labels.toArray(new String[0]), (d, i) -> {
          KeyValue value = values.get(i);
          if (value.hasFlagsAny(KeyValue.FLAG_LATCH))
            listener.showResult(value); // The initial latch only changes pointer flags.
          pointers.activateSelection(key, value, mods, i >= holdStart);
        }).setNegativeButton(android.R.string.cancel, null).show();
  }

  private void addChoice(List<String> labels, List<KeyValue> values, String action, KeyValue value)
  {
    if (value != null)
    {
      labels.add(getContext().getString(R.string.layout_editor_try_choice, action, valueLabel(value)));
      values.add(value);
    }
  }

  String valueLabel(KeyValue value)
  {
    switch (value.getKind())
    {
      case Char:
        return value.getChar() == ' ' ? getContext().getString(R.string.layout_editor_try_space) : value.displayLabel();
      case Keyevent:
        String name = KeyEvent.keyCodeToString(value.getKeyevent());
        return name.startsWith("KEYCODE_") ? name.substring("KEYCODE_".length()) : name;
      case Event: return value.getEvent().name();
      case Editing: return value.getEditing().name();
      case Modifier: return value.getModifier().name();
      case Placeholder: return value.getPlaceholder().name();
      case Slider: return value.getSlider().name();
      default: return value.displayLabel();
    }
  }

  private float inset() { return 4 * density; }
  private float unitWidth() { return Math.max(0, getWidth() - 2 * inset()) / keyboard.keysWidth; }
  private float unitHeight()
  {
    float units = keyboard.keysHeight + (appended == null ? 0 : appended.height + appended.shift);
    return units <= 0 ? 0 : Math.max(0, getHeight() - 2 * inset()) / units;
  }

  @Override protected void onDraw(Canvas canvas)
  {
    super.onDraw(canvas);
    if (keyboard == null)
      return;
    float w = unitWidth(), h = unitHeight(), y = inset();
    Pointers.Modifiers mods = trying ? pointers.getModifiers() : Pointers.Modifiers.EMPTY;
    for (int r = 0; r < rowCount(); r++)
    {
      KeyboardData.Row row = row(r);
      y += row.shift * h;
      float height = row.height * h, x = inset();
      for (int k = 0; k < row.keys.size(); k++)
      {
        KeyboardData.Key key = row.keys.get(k);
        x += key.shift * w;
        float width = key.width * w;
        if (width > 2 && height > 2 && x < getWidth())
          drawKey(canvas, key, mods, x, y, width, height,
              trying ? pointers.isKeyDown(key) : r == selectedRow && k == selectedKey);
        x += width;
      }
      y += height;
    }
    HoldPopup popup = pointers.holdPopup();
    if (popup != null)
      for (int i = 0; i < popup.slots; i++)
      {
        float x = popup.left + i * popup.cellWidth;
        paint.setColor(popup.isHighlighted(i) ? 0xff276eb2 : 0xff10151b);
        canvas.drawRect(x, popup.top, x + popup.cellWidth - 1, popup.top + popup.height, paint);
        KeyValue value = popup.value(i);
        String label = popup.isPageControl(i) ? popup.pageLabel() : value == null ? "" : value.displayLabel();
        text(canvas, label, value, x + popup.cellWidth / 2, popup.top + popup.height / 2,
            Math.min(popup.height * .5f, 22 * density), popup.cellWidth - 4, 0xffffffff);
      }
  }

  private void drawKey(Canvas canvas, KeyboardData.Key key, Pointers.Modifiers mods,
      float x, float y, float w, float h, boolean selected)
  {
    paint.setColor(selected ? 0xff276eb2 : key.role == KeyboardData.Key.Role.Normal
        ? 0xff374352 : 0xff4b596a);
    canvas.drawRoundRect(x + 1, y + 1, x + w - 1, y + h - 1, 4 * density, 4 * density, paint);
    float size = Math.min(w, h);
    for (int i = 0; i < key.keys.length; i++)
    {
      KeyValue value = trying ? modifyKey(key.keys[i], mods) : key.keys[i];
      if (value == null)
        continue;
      String label = value.displayLabel();
      if (i == 0)
      {
        String name = keyboard.spacebar_label(value, true);
        if (name != null)
        {
          label = name;
          value = null;
        }
      }
      text(canvas, label, value, x + w * (.5f + X[i] * .29f), y + h * (.5f + Y[i] * .29f),
          Math.min((i == 0 ? .42f : .23f) * size, (i == 0 ? 25 : 13) * density),
          w * (i == 0 ? .60f : .33f), i == 0 ? 0xffffffff : 0xffd4dfed);
    }
    if (key.indication != null)
      text(canvas, key.indication, null, x + w / 2, y + h * .91f, size * .18f, w * .55f, 0xffe8d49c);
    if (!key.hold.isEmpty())
    {
      paint.setColor(0xffe8d49c);
      canvas.drawCircle(x + w - Math.min(w, 5 * density) / 2 - 2,
          y + h / 2, Math.min(size * .055f, 1.7f * density), paint);
    }
  }

  private void text(Canvas canvas, String label, KeyValue key, float x, float y,
      float size, float width, int color)
  {
    if (label.isEmpty() || size <= 0 || width <= 0)
      return;
    paint.setTypeface(key != null && key.hasFlagsAny(KeyValue.FLAG_KEY_FONT) ? keyFont : Typeface.DEFAULT);
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTextSize(size);
    paint.setColor(color);
    float measured = paint.measureText(label);
    if (measured > width)
      paint.setTextSize(size * width / measured);
    canvas.drawText(label, x, y - (paint.ascent() + paint.descent()) / 2, paint);
  }

  private void hit(float x, float y, int id, long eventTime)
  {
    float w = unitWidth(), h = unitHeight(), top = inset();
    for (int r = 0; r < rowCount(); r++)
    {
      KeyboardData.Row row = row(r);
      top += row.shift * h;
      float end = top + row.height * h;
      if (y >= top && y < end)
      {
        float left = inset();
        for (int c = 0; c < row.keys.size(); c++)
        {
          KeyboardData.Key key = row.keys.get(c);
          left += key.shift * w;
          float right = left + key.width * w;
          if (x >= left && x < right)
          {
            if (trying)
              pointers.onTouchDown(x, y, id, key, eventTime);
            else if (r < keyboard.rows.size())
              listener.selectKey(r, c);
            return;
          }
          left = right;
        }
        return;
      }
      top = end;
    }
  }

  @Override public boolean onTouchEvent(MotionEvent event)
  {
    if (keyboard == null)
      return false;
    int i = event.getActionIndex();
    float x = event.getX(i), y = event.getY(i);
    if (!trying)
    {
      if (event.getActionMasked() == MotionEvent.ACTION_UP)
      {
        performClick();
        hit(x, y, -1, event.getEventTime());
      }
      return true;
    }
    int id = event.getPointerId(i);
    switch (event.getActionMasked())
    {
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_POINTER_DOWN: hit(x, y, id, event.getEventTime()); break;
      case MotionEvent.ACTION_MOVE:
        for (int p = 0; p < event.getPointerCount(); p++)
          pointers.onTouchMove(event.getX(p), event.getY(p), event.getPointerId(p));
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_POINTER_UP: pointers.onTouchUp(id, x, y, false, event.getEventTime()); break;
      case MotionEvent.ACTION_CANCEL: pointers.onTouchCancel(); break;
    }
    return true;
  }

  @Override public boolean performClick() { return super.performClick(); }

  @Override protected void onDetachedFromWindow()
  {
    pointers.clear();
    super.onDetachedFromWindow();
  }

  @Override public KeyValue modifyKey(KeyValue key, Pointers.Modifiers mods)
  {
    return KeyModifier.modify(key, mods, keyboard.modmap);
  }

  @Override public HoldPopup openHoldPopup(KeyboardData.Key key, KeyValue center,
      Pointers.Modifiers mods, float x, float y)
  {
    float top = inset(), h = unitHeight();
    for (int i = 0; i < rowCount(); i++)
    {
      KeyboardData.Row row = row(i);
      top += row.shift * h;
      float bottom = top + row.height * h;
      if (row.keys.contains(key))
        return HoldPopup.open(holdOptions(key, center, mods),
            x, y, getWidth(), getHeight(), 44 * density, top, bottom);
      top = bottom;
    }
    return null;
  }

  private List<KeyValue> holdOptions(KeyboardData.Key key, KeyValue center, Pointers.Modifiers mods)
  {
    // Try uses the authored layout rather than the IME's locale-filtered copy.
    return key.holdOptions(false, false, prefs.getBoolean(Config.HOLD_POPUP_INCLUDE_SWIPES, false),
        center, value -> modifyKey(value, mods));
  }

  @Override public void onPointerDown(KeyValue key, boolean swipe) { invalidate(); }
  @Override public void onPointerFlagsChanged(boolean vibrate) { invalidate(); }
  @Override public void onPointerUp(KeyValue key, Pointers.Modifiers mods)
  {
    listener.showResult(key);
    invalidate();
  }
  @Override public void onPointerHold(KeyValue key, Pointers.Modifiers mods, VibratorCompat.Mode strength)
  {
    onPointerUp(key, mods);
  }
}
