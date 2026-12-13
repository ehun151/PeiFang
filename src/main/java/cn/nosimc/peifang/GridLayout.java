package cn.nosimc.peifang;

/** Vanilla shaped recipes ignore empty outer rows/columns and allow horizontal mirroring. */
final class GridLayout {
    final int width;
    final int height;
    final int[] cells;

    private GridLayout(int width, int height, int[] cells) {
        this.width = width;
        this.height = height;
        this.cells = cells;
    }

    static GridLayout of(boolean[] occupied) {
        if (occupied.length != 9) throw new IllegalArgumentException("材料必须是 3×3 的九个格子。");
        int left = 3, right = -1, top = 3, bottom = -1;
        for (int i = 0; i < 9; i++) if (occupied[i]) {
            left = Math.min(left, i % 3); right = Math.max(right, i % 3);
            top = Math.min(top, i / 3); bottom = Math.max(bottom, i / 3);
        }
        if (right < 0) throw new IllegalArgumentException("请至少放入一种合成材料。");
        int width = right - left + 1, height = bottom - top + 1;
        int[] cells = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int index = (top + y) * 3 + left + x;
            cells[y * width + x] = occupied[index] ? index : -1;
        }
        return new GridLayout(width, height, cells);
    }

    String[] shape() {
        String[] rows = new String[height];
        for (int y = 0; y < height; y++) {
            char[] row = new char[width];
            for (int x = 0; x < width; x++) {
                int cell = cells[y * width + x];
                row[x] = cell < 0 ? ' ' : (char) ('A' + cell);
            }
            rows[y] = new String(row);
        }
        return rows;
    }

    int cell(int x, int y, boolean mirror) {
        return cells[y * width + (mirror ? width - 1 - x : x)];
    }
}
