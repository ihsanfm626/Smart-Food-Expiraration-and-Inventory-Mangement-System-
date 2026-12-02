package id.ac.unsil.freshstock.view;

import java.awt.*;
import javax.swing.*;

/** Konten mengikuti lebar viewport dan menyediakan scroll vertikal saat ruang terbatas. */
public final class ScrollContent extends JPanel implements Scrollable {
    private static final long serialVersionUID = 1L;
    public ScrollContent(LayoutManager layout) { super(layout); }
    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 18; }
    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return Math.max(18, visible.height - 18); }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
}
