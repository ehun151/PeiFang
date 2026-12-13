package cn.nosimc.peifang;

import org.junit.Test;
import static org.junit.Assert.*;

public class GridLayoutTest {
    private boolean[] occupied(int... slots) {
        boolean[] grid = new boolean[9];
        for (int slot : slots) grid[slot] = true;
        return grid;
    }

    @Test public void removesEmptyOuterRowsAndColumns() {
        GridLayout layout = GridLayout.of(occupied(4, 5, 7, 8));
        assertEquals(2, layout.width); assertEquals(2, layout.height);
        assertArrayEquals(new String[]{"EF", "HI"}, layout.shape());
    }
    @Test public void retainsEmptyInteriorSlots() {
        GridLayout layout = GridLayout.of(occupied(0, 2, 6, 8));
        assertArrayEquals(new String[]{"A C", "   ", "G I"}, layout.shape());
    }
    @Test public void singleBottomRightCellBecomesOneByOne() {
        GridLayout layout = GridLayout.of(occupied(8));
        assertArrayEquals(new String[]{"I"}, layout.shape());
        assertEquals(8, layout.cell(0, 0, true));
    }
    @Test public void horizontalMirroringDoesNotInvertRows() {
        GridLayout layout = GridLayout.of(occupied(1, 2, 4));
        assertEquals(2, layout.cell(0, 0, true));
        assertEquals(1, layout.cell(1, 0, true));
        assertEquals(-1, layout.cell(0, 1, true));
        assertEquals(4, layout.cell(1, 1, true));
    }
    @Test public void rejectsEmptyRecipe() {
        assertThrows(IllegalArgumentException.class, () -> GridLayout.of(new boolean[9]));
    }
    @Test public void rejectsNonNineSlotGrid() {
        assertThrows(IllegalArgumentException.class, () -> GridLayout.of(new boolean[4]));
    }
}
