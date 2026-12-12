package juloo.keyboard2;

import java.util.List;

/** Geometry and pointer selection for a single hold gesture, independent of the view. */
final class HoldPopup
{
  private static final int PAGE_SIZE = 8;

  final float left, top, cellWidth, height;
  final int slots;
  private final List<KeyValue> options;
  private final int pages;
  private int page, hovered = -1;

  static HoldPopup open(List<KeyValue> options, float x, float y,
      float width, float height, float preferredSize, float rowTop, float rowBottom)
  {
    if (options.isEmpty() || width <= 0 || height <= 0 || preferredSize <= 0
        || x < 0 || x >= width || y < 0 || y >= height)
      return null;
    int slots = options.size() > PAGE_SIZE ? PAGE_SIZE + 1 : options.size();
    float cellWidth = Math.min(width / slots, preferredSize);
    float gap = Math.min(preferredSize / 8, height / 8);
    float upperEdge = Math.min(y, rowTop) - gap;
    float lowerEdge = Math.max(y, rowBottom) + gap;
    if (Math.max(upperEdge, height - lowerEdge) < preferredSize / 2)
    {
      // Single-row or very short views may only have room on the held row.
      upperEdge = y - gap;
      lowerEdge = y + gap;
    }
    float above = upperEdge;
    float below = height - lowerEdge;
    boolean placeAbove = above >= preferredSize / 2 || above >= below;
    float cellHeight = Math.min(preferredSize, placeAbove ? above : below);
    float left = Math.max(0, Math.min(x - slots * cellWidth / 2, width - slots * cellWidth));
    float top = placeAbove ? upperEdge - cellHeight : lowerEdge;
    return new HoldPopup(options, slots, left, top, cellWidth, cellHeight);
  }

  private HoldPopup(List<KeyValue> values, int count, float x, float y, float w, float h)
  {
    options = values;
    pages = 1 + (values.size() - 1) / PAGE_SIZE;
    slots = count;
    left = x; top = y; cellWidth = w; height = h;
  }

  boolean isPageControl(int slot) { return pages > 1 && slot == PAGE_SIZE; }
  boolean isHighlighted(int slot) { return hovered == slot && value(slot) != null; }
  String pageLabel() { return (page + 1) + "/" + pages + " >"; }

  KeyValue value(int slot)
  {
    if (slot < 0 || slot >= slots || isPageControl(slot))
      return null;
    int index = page * PAGE_SIZE + slot;
    return index < options.size() ? options.get(index) : null;
  }

  private int slotAt(float x, float y)
  {
    if (y < top || y >= top + height || x < left || x >= left + slots * cellWidth)
      return -1;
    return (int)((x - left) / cellWidth);
  }

  boolean move(float x, float y)
  {
    int slot = slotAt(x, y);
    if (hovered == slot)
      return false;
    hovered = slot;
    if (isPageControl(slot))
      page = (page + 1) % pages;
    return true;
  }

  KeyValue valueAt(float x, float y) { return value(slotAt(x, y)); }
}
