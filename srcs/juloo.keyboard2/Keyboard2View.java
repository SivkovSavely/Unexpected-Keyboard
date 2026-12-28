package juloo.keyboard2;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import java.util.Arrays;
import java.util.List;

public class Keyboard2View extends View
  implements View.OnTouchListener, Pointers.IPointerEventHandler
{
  private KeyboardData _keyboard;
  private final boolean _embedded_row;
  private boolean _text_layout;

  /** The key holding the shift key is used to set shift state from
      autocapitalisation. */
  private KeyboardData.Key _shift_key;

  /** Used to add fake pointers. */
  private KeyboardData.Key _compose_key;

  private Pointers _pointers;

  private Pointers.Modifiers _mods;
  interface ShiftListener { void setShift(boolean shifted); }
  private ShiftListener _shiftListener;

  void setShiftListener(ShiftListener listener) { _shiftListener = listener; }

  private static int _currentWhat = 0;

  private Config _config;

  private float _keyWidth;
  Runnable geometryChanged;

  juloo.keyboard2.suggestions.KeyGeometry suggestionGeometry()
  {
    if (!_text_layout || _keyboard == null) return null;
    float width = getResources().getDisplayMetrics().widthPixels
        - Math.max(_config.horizontal_margin, _insets_left)
        - Math.max(_config.horizontal_margin, _insets_right);
    return juloo.keyboard2.suggestions.KeyGeometry.from(_keyboard, width / _keyboard.keysWidth,
        Theme.Computed.row_height(_config, _keyboard.keysHeight));
  }
  private float _mainLabelSize;
  private float _subLabelSize;
  private float _marginRight;
  private float _marginLeft;
  private float _marginBottom;
  private int _insets_left = 0;
  private int _insets_right = 0;
  private int _insets_bottom = 0;

  private Theme _theme;
  private Theme.Computed _tc;

  private static RectF _tmpRect = new RectF();
  private final Paint _hold_popup_paint = new Paint(Paint.ANTI_ALIAS_FLAG);

  enum Vertical
  {
    TOP,
    CENTER,
    BOTTOM
  }

  public Keyboard2View(Context context, AttributeSet attrs)
  {
    this(context, attrs, false);
  }

  Keyboard2View(Context context, AttributeSet attrs, boolean embeddedRow)
  {
    super(context, attrs);
    _embedded_row = embeddedRow;
    _theme = new Theme(getContext(), attrs);
    _config = Config.globalConfig();
    _pointers = new Pointers(this, _config);
    refresh_navigation_bar(context);
    setOnTouchListener(this);
    int layout_id = (attrs == null) ? 0 :
      attrs.getAttributeResourceValue(null, "layout", 0);
    if (layout_id == 0)
      reset();
    else
      setKeyboard(KeyboardData.load(getResources(), layout_id), false);
  }

  private Window getParentWindow(Context context)
  {
    if (context instanceof InputMethodService)
      return ((InputMethodService)context).getWindow().getWindow();
    if (context instanceof ContextWrapper)
      return getParentWindow(((ContextWrapper)context).getBaseContext());
    return null;
  }

  public void refresh_navigation_bar(Context context)
  {
    if (VERSION.SDK_INT < 21)
      return;
    // The intermediate Window is a [Dialog].
    Window w = getParentWindow(context);
    w.setNavigationBarColor(_theme.colorNavBar);
    if (VERSION.SDK_INT < 26)
      return;
    int uiFlags = getSystemUiVisibility();
    if (_theme.isLightNavBar)
      uiFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    else
      uiFlags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    setSystemUiVisibility(uiFlags);
  }

  Config.IKeyEventHandler localHandler;

  private Config.IKeyEventHandler handler()
  {
    return localHandler == null ? _config.handler : localHandler;
  }

  public void setKeyboard(KeyboardData kw, boolean text_layout)
  {
    _keyboard = kw;
    _text_layout = text_layout;
    _shift_key = _keyboard.findKeyWithValue(KeyValue.SHIFT);
    _compose_key = _keyboard.findKeyWithValue(KeyValue.COMPOSE);
    if (localHandler == null) KeyModifier.set_modmap(_keyboard.modmap);
    reset();
  }

  public void reset()
  {
    _pointers.clear();
    if (_mods != null && _mods.size() != 0)
      updateFlags();
    else
      _mods = Pointers.Modifiers.EMPTY;
    requestLayout();
    invalidate();
  }

  void set_fake_ptr_latched(KeyboardData.Key key, KeyValue kv, boolean latched,
      boolean lock)
  {
    if (_keyboard == null || key == null)
      return;
    _pointers.set_fake_pointer_state(key, kv, latched, lock);
  }

  void clearShift() { _pointers.clearShift(); }

  /** Called by auto-capitalisation. */
  public void set_shift_state(boolean latched, boolean lock)
  {
    set_fake_ptr_latched(_shift_key, KeyValue.SHIFT, latched, lock);
  }

  /** Called from [KeyEventHandler]. */
  public void set_compose_pending(boolean pending)
  {
    set_fake_ptr_latched(_compose_key, KeyValue.COMPOSE, pending, false);
  }

  /** Called from [Keybard2.onUpdateSelection].  */
  public void set_selection_state(boolean selection_state)
  {
    if (_config.editor_config.selection_mode_enabled)
      set_fake_ptr_latched(KeyboardData.Key.EMPTY,
          KeyValue.SELECTION_MODE, selection_state, true);
  }

  public KeyValue modifyKey(KeyValue k, Pointers.Modifiers mods)
  {
    return KeyModifier.modify(k, mods, _keyboard.modmap);
  }

  void tapKey(KeyValue value)
  {
    final int virtualPointer = Pointers.UNICODE_POINTER;
    long time = SystemClock.uptimeMillis();
    _pointers.onTouchDown(0, 0, virtualPointer, KeyboardData.Key.EMPTY.withKeyValue(0, value), time);
    _pointers.onTouchUp(virtualPointer, 0, 0, false, time);
  }

  @Override
  public HoldPopup openHoldPopup(KeyboardData.Key key, KeyValue center,
      Pointers.Modifiers mods, float x, float y)
  {
    float top = key_area_top();
    for (KeyboardData.Row row : _keyboard.rows)
    {
      top += row.shift * _tc.row_height;
      float bottom = top + row.height * _tc.row_height;
      if (row.keys.contains(key))
        return HoldPopup.open(key.holdOptions(_keyboard.built_in, _config.hold_popup_enabled,
              _config.hold_popup_include_swipes, center, value -> modifyKey(value, mods)),
            x, y, getWidth(), getHeight(), _tc.row_height, top, bottom);
      top = bottom;
    }
    return null;
  }

  public void onPointerDown(KeyValue k, boolean isSwipe)
  {
    updateFlags();
    handler().key_down(k, isSwipe);
    invalidate();
    vibrate();
  }

  public void onPointerUp(KeyValue k, Pointers.Modifiers mods)
  {
    // [key_up] must be called before [updateFlags]. The latter might disable
    // flags.
    handler().key_up(k, mods);
    updateFlags();
    invalidate();
  }

  public void onPointerHold(KeyValue k, Pointers.Modifiers mods,
      VibratorCompat.Mode vibration_mode)
  {
    handler().key_up(k, mods);
    updateFlags();
    VibratorCompat.vibrate(this, _config, vibration_mode);
  }

  public void onPointerFlagsChanged(boolean shouldVibrate)
  {
    updateFlags();
    invalidate();
    if (shouldVibrate)
      vibrate();
  }

  private void updateFlags()
  {
    _mods = _pointers.getModifiers();
    handler().mods_changed(_mods);
    if (_shiftListener != null)
      _shiftListener.setShift(_mods.has(KeyValue.Modifier.SHIFT));
  }

  @Override
  public boolean onTouch(View v, MotionEvent event)
  {
    int p;
    switch (event.getActionMasked())
    {
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_POINTER_UP:
        p = event.getActionIndex();
        _pointers.onTouchUp(event.getPointerId(p), event.getX(p), event.getY(p),
            (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0, event.getEventTime());
        break;
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_POINTER_DOWN:
        p = event.getActionIndex();
        float tx = event.getX(p);
        float ty = event.getY(p);
        KeyboardData.Key key = getKeyAtPosition(tx, ty);
        _pointers.onTouchDown(tx, ty, event.getPointerId(p), key, event.getEventTime());
        break;
      case MotionEvent.ACTION_MOVE:
        for (p = 0; p < event.getPointerCount(); p++)
          _pointers.onTouchMove(event.getX(p), event.getY(p), event.getPointerId(p));
        break;
      case MotionEvent.ACTION_CANCEL:
        _pointers.onTouchCancel();
        break;
      default:
        return (false);
    }
    return (true);
  }

  private KeyboardData.Row getRowAtPosition(float ty)
  {
    float y = key_area_top();
    if (ty < y)
      return null;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += (row.shift + row.height) * _tc.row_height;
      if (ty < y)
        return row;
    }
    return null;
  }

  private float key_area_top() { return _embedded_row ? 0f : _config.marginTop; }

  private KeyboardData.Key getKeyAtPosition(float tx, float ty)
  {
    KeyboardData.Row row = getRowAtPosition(ty);
    float x = _marginLeft;
    if (row == null || tx < x)
      return null;
    for (KeyboardData.Key key : row.keys)
    {
      float xLeft = x + key.shift * _keyWidth;
      float xRight = xLeft + key.width * _keyWidth;
      if (tx < xLeft)
        return null;
      if (tx < xRight)
        return key;
      x = xRight;
    }
    return null;
  }

  private void vibrate()
  {
    VibratorCompat.vibrate(this, _config, VibratorCompat.Mode.TAP);
  }

  @Override
  public void onMeasure(int wSpec, int hSpec)
  {
    DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
    int width = _embedded_row ? MeasureSpec.getSize(wSpec) : dm.widthPixels;
    _marginLeft = Math.max(_config.horizontal_margin, _insets_left);
    _marginRight = Math.max(_config.horizontal_margin, _insets_right);
    _marginBottom = _config.margin_bottom + _insets_bottom;
    _keyWidth = (width - _marginLeft - _marginRight) / _keyboard.keysWidth;
    int embeddedHeight = _embedded_row ? MeasureSpec.getSize(hSpec) : 0;
    _tc = _embedded_row
        ? new Theme.Computed(_theme, _config, _keyWidth, _keyboard.keysHeight, embeddedHeight / _keyboard.keysHeight, 0)
        : new Theme.Computed(_theme, _config, _keyWidth, _keyboard);
    if (localHandler != null && MeasureSpec.getMode(hSpec) != MeasureSpec.UNSPECIFIED)
    {
      // Reserve the search header and at least one row of emoji results.
      float available = MeasureSpec.getSize(hSpec) - 96 * dm.density - _config.marginTop - _marginBottom;
      if (_tc.row_height * _keyboard.keysHeight > available)
        _tc = new Theme.Computed(_theme, _config, _keyWidth, _keyboard.keysHeight,
            Math.max(1f, available / _keyboard.keysHeight), _config.marginTop);
    }
    // Compute the size of labels based on the width or the height of keys. The
    // margin around keys is taken into account. Keys normal aspect ratio is
    // assumed to be 3/2 for a 10 columns layout. It's generally more, the
    // width computation is useful when the keyboard is unusually high.
    float labelBaseSize = Math.min(
        _tc.row_height - _tc.vertical_margin,
        (width / 10 - _tc.horizontal_margin) * 3/2
        ) * _config.characterSize;
    _mainLabelSize = labelBaseSize * _config.labelTextSize;
    _subLabelSize = labelBaseSize * _config.sublabelTextSize;
    int height = _embedded_row ? embeddedHeight :
      (int)(_tc.row_height * _keyboard.keysHeight
          + _config.marginTop + _marginBottom);
    setMeasuredDimension(width, height);
  }

  Rect _cached_exclusion_rect = new Rect();
  List<Rect> _cached_exclusion_rects = Arrays.asList(_cached_exclusion_rect);
  @Override
  public void onLayout(boolean changed, int left, int top, int right, int bottom)
  {
    if (!changed)
      return;
    if (_pointers.holdPopup() != null)
      _pointers.onTouchCancel();
    // Since SDK 30, this is done automatically:
    // https://android.googlesource.com/platform/frameworks/base/+/android11-release/core/java/android/inputmethodservice/InputMethodService.java#852
    if (VERSION.SDK_INT == 29)
    {
      // Disable the back-gesture on the keyboard area
      _cached_exclusion_rect.set(
          left + (int)_marginLeft,
          top + (int)_config.marginTop,
          right - (int)_marginRight,
          bottom - (int)_marginBottom);
      setSystemGestureExclusionRects(_cached_exclusion_rects);
    }
  }

  @Override
  public WindowInsets onApplyWindowInsets(WindowInsets wi)
  {
    // LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS is set in [Keyboard2#updateSoftInputWindowLayoutParams] for SDK_INT >= 35.
    if (VERSION.SDK_INT < 35)
      return wi;
    int insets_types =
      WindowInsets.Type.systemBars()
      | WindowInsets.Type.displayCutout();
    Insets insets = wi.getInsets(insets_types);
    boolean changed = _insets_left != insets.left || _insets_right != insets.right;
    _insets_left = insets.left;
    _insets_right = insets.right;
    _insets_bottom = insets.bottom;
    if (changed && geometryChanged != null) geometryChanged.run();
    return WindowInsets.CONSUMED;
  }

  /** Horizontal and vertical position of the 9 indexes. */
  static final Paint.Align[] LABEL_POSITION_H = new Paint.Align[]{
    Paint.Align.CENTER, Paint.Align.LEFT, Paint.Align.RIGHT, Paint.Align.LEFT,
    Paint.Align.RIGHT, Paint.Align.LEFT, Paint.Align.RIGHT,
    Paint.Align.CENTER, Paint.Align.CENTER
  };

  static final Vertical[] LABEL_POSITION_V = new Vertical[]{
    Vertical.CENTER, Vertical.TOP, Vertical.TOP, Vertical.BOTTOM,
    Vertical.BOTTOM, Vertical.CENTER, Vertical.CENTER, Vertical.TOP,
    Vertical.BOTTOM
  };

  @Override
  protected void onDraw(Canvas canvas)
  {
    if (_tc.keyboard_background_paint != null)
    {
      canvas.drawRect(
              0,
              0,
              getWidth(),
              getHeight(),
              _tc.keyboard_background_paint);
    }

    float y = _tc.margin_top;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += row.shift * _tc.row_height;
      float x = _marginLeft + _tc.margin_left;
      float keyH = row.height * _tc.row_height - _tc.vertical_margin;
      for (KeyboardData.Key k : row.keys)
      {
        x += k.shift * _keyWidth;
        float keyW = _keyWidth * k.width - _tc.horizontal_margin;
        boolean isKeyDown = _pointers.isKeyDown(k);
        Theme.Computed.Key tc_key;
        if (isKeyDown)
          tc_key = _tc.key_activated;
        else
          switch (k.role)
          {
            case Action: tc_key = _tc.key_action; break;
            case Space_bar: tc_key = _tc.key_space_bar; break;
            case Suggestion: tc_key = _tc.key_suggestion; break;
            default:
            case Normal: tc_key = _tc.key; break;
          }
        drawKeyFrame(canvas, x, y, keyW, keyH, tc_key);
        if (k.keys[0] != null)
          drawLabel(canvas, k, x, y, keyW, keyH, isKeyDown, tc_key);
        for (int i = 1; i < 9; i++)
        {
          if (k.keys[i] != null)
            drawSubLabel(canvas, k.keys[i], x, y, keyW, keyH, i, isKeyDown, tc_key);
        }
        drawIndication(canvas, k, x, y, keyW, keyH, _tc);
        x += _keyWidth * k.width;
      }
      y += row.height * _tc.row_height;
    }
    HoldPopup popup = _pointers.holdPopup();
    if (popup != null)
      drawHoldPopup(canvas, popup);
  }

  @Override
  public void onDetachedFromWindow()
  {
    _pointers.onTouchCancel();
    super.onDetachedFromWindow();
  }

  private void drawHoldPopup(Canvas canvas, HoldPopup popup)
  {
    float bottom = popup.top + popup.height;
    _hold_popup_paint.setColor(_theme.colorKeyAction | 0xFF000000);
    canvas.drawRect(popup.left, popup.top, popup.left + popup.slots * popup.cellWidth,
        bottom, _hold_popup_paint);
    float inset = Math.min(popup.cellWidth, popup.height) * 0.04f;
    for (int i = 0; i < popup.slots; i++)
    {
      KeyValue value = popup.value(i);
      boolean control = popup.isPageControl(i);
      if (value == null && !control)
        continue;
      boolean selected = popup.isHighlighted(i);
      float left = popup.left + i * popup.cellWidth;
      _hold_popup_paint.setColor((selected ? _theme.colorKeyActivated : _theme.colorKey) | 0xFF000000);
      canvas.drawRoundRect(left + inset, popup.top + inset, left + popup.cellWidth - inset,
          bottom - inset, 2 * inset, 2 * inset, _hold_popup_paint);
      String label = control ? popup.pageLabel() : value.displayLabel();
      boolean keyFont = value != null && value.usesKeyFont();
      float size = Math.min(control ? _subLabelSize : scaleTextSize(value, true), popup.height * 0.65f);
      Paint p = _tc.key.label_paint(keyFont, selected ? _theme.activatedColor : _theme.labelColor, size);
      float textWidth = p.measureText(label);
      float available = popup.cellWidth - 4 * inset;
      if (textWidth > available)
        p.setTextSize(size * available / textWidth);
      canvas.drawText(label, left + popup.cellWidth / 2,
          (popup.top + bottom - p.ascent() - p.descent()) / 2, p);
    }
  }

  /** Draw borders and background of the key. */
  void drawKeyFrame(Canvas canvas, float x, float y, float keyW, float keyH,
      Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    float w = tc.border_width;
    float padding = w / 2.f;
    _tmpRect.set(x + padding, y + padding, x + keyW - padding, y + keyH - padding);
    canvas.drawRoundRect(_tmpRect, r, r, tc.bg_paint);
    if (w > 0.f)
    {
      float overlap = r - r * 0.85f + w; // sin(45°)
      drawBorder(canvas, x, y, x + overlap, y + keyH, tc.border_left_paint, tc);
      drawBorder(canvas, x + keyW - overlap, y, x + keyW, y + keyH, tc.border_right_paint, tc);
      drawBorder(canvas, x, y, x + keyW, y + overlap, tc.border_top_paint, tc);
      drawBorder(canvas, x, y + keyH - overlap, x + keyW, y + keyH, tc.border_bottom_paint, tc);
    }
  }

  /** Clip to draw a border at a time. This allows to call [drawRoundRect]
      several time with the same parameters but a different Paint. */
  void drawBorder(Canvas canvas, float clipl, float clipt, float clipr,
      float clipb, Paint paint, Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    canvas.save();
    canvas.clipRect(clipl, clipt, clipr, clipb);
    canvas.drawRoundRect(_tmpRect, r, r, paint);
    canvas.restore();
  }

  private int labelColor(KeyValue k, boolean isKeyDown, boolean sublabel)
  {
    if (isKeyDown)
    {
      int flags = _pointers.getKeyFlags(k);
      if (flags != -1)
      {
        if ((flags & Pointers.FLAG_P_LOCKED) != 0)
          return _theme.lockedColor;
        return _theme.activatedColor;
      }
      return _theme.pressedColor;
    }
    if (k.hasFlagsAny(KeyValue.FLAG_SECONDARY | KeyValue.FLAG_GREYED))
    {
      if (k.hasFlagsAny(KeyValue.FLAG_GREYED))
        return _theme.greyedLabelColor;
      return _theme.secondaryLabelColor;
    }
    return sublabel ? _theme.subLabelColor : _theme.labelColor;
  }

  private void drawLabel(Canvas canvas, KeyboardData.Key key, float x, float y,
      float keyW, float keyH, boolean isKeyDown, Theme.Computed.Key tc)
  {
    KeyValue kv = modifyKey(key.keys[0], _mods);
    if (kv == null)
      return;
    float textSize = scaleTextSize(kv, true);
    int color = labelColor(kv, isKeyDown, false);
    String label = _keyboard.spacebar_label(kv, _text_layout);
    Paint p;
    if (label == null && !kv.hasDisplay())
    {
      label = kv.displayLabel();
      p = tc.label_paint(kv.usesKeyFont(), color, textSize);
    }
    else
    {
      if (label == null) label = kv.displayLabel();
      p = tc.label_paint(false, color, textSize);
      // Keep room for side swipes without shrinking long names to illegibility.
      float side = (key.keys[5] != null || key.keys[6] != null) ? _subLabelSize : 0f;
      float maxWidth = keyW - 2f * Math.min(_config.keyPadding + side, keyW / 3f);
      if (p.measureText(label) > maxWidth)
      {
        android.text.TextPaint paint = new android.text.TextPaint(p);
        label = android.text.TextUtils.ellipsize(label, paint,
            Math.max(0f, maxWidth), android.text.TextUtils.TruncateAt.END).toString();
      }
    }
    canvas.drawText(label, x + keyW / 2f,
        (keyH - p.ascent() - p.descent()) / 2f + y, p);
  }

  private void drawSubLabel(Canvas canvas, KeyValue kv, float x, float y,
      float keyW, float keyH, int sub_index, boolean isKeyDown,
      Theme.Computed.Key tc)
  {
    Paint.Align a = LABEL_POSITION_H[sub_index];
    Vertical v = LABEL_POSITION_V[sub_index];
    kv = modifyKey(kv, _mods);
    if (kv == null)
      return;
    float textSize = scaleTextSize(kv, false);
    Paint p = tc.sublabel_paint(kv.usesKeyFont(), labelColor(kv, isKeyDown, true), textSize, a);
    float subPadding = _config.keyPadding;
    if (v == Vertical.CENTER)
      y += (keyH - p.ascent() - p.descent()) / 2f;
    else
      y += (v == Vertical.TOP) ? subPadding - p.ascent() : keyH - subPadding - p.descent();
    if (a == Paint.Align.CENTER)
      x += keyW / 2f;
    else
      x += (a == Paint.Align.LEFT) ? subPadding : keyW - subPadding;
    String label = kv.displayLabel();
    if (kv.hasDisplay() && p.measureText(label) > keyW / 2f)
      label = android.text.TextUtils.ellipsize(label, new android.text.TextPaint(p),
          Math.max(0, keyW / 2f), android.text.TextUtils.TruncateAt.END).toString();
    int label_len = label.length();
    // Limit the label of string keys to 3 characters
    if (label_len > 3 && !kv.hasDisplay() && kv.getKind() == KeyValue.Kind.String)
      label_len = 3;
    canvas.drawText(label, 0, label_len, x, y, p);
  }

  private void drawIndication(Canvas canvas, KeyboardData.Key k, float x,
      float y, float keyW, float keyH, Theme.Computed tc)
  {
    if (k.indication == null || k.indication.equals(""))
      return;
    Paint p = tc.indication_paint;
    p.setTextSize(_subLabelSize);
    canvas.drawText(k.indication, 0, k.indication.length(),
        x + keyW / 2f, (keyH - p.ascent() - p.descent()) * 4/5 + y, p);
  }

  private float scaleTextSize(KeyValue k, boolean main_label)
  {
    float smaller_font = k.hasFlagsAny(KeyValue.FLAG_SMALLER_FONT) ? 0.75f : 1.f;
    float label_size = main_label ? _mainLabelSize : _subLabelSize;
    return label_size * smaller_font;
  }
}
