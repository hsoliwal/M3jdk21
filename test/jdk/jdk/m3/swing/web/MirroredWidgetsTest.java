/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and Contributors to the Synexia Project
 */

/*
 * @test
 * @summary From right to left a web widget paints the mirror image of what it paints from left to
 *          right, also while it is open, and a panel beside a target stays below the target
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true MirroredWidgetsTest
 */

import static jdk.m3.swing.web.model.M3WebStates.CHECKED;
import static jdk.m3.swing.web.model.M3WebStates.FOCUS;
import static jdk.m3.swing.web.model.M3WebStates.OPEN;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import jdk.m3.swing.web.model.M3AccordionModel;
import jdk.m3.swing.web.model.M3AlertBannerModel;
import jdk.m3.swing.web.model.M3AppBarModel;
import jdk.m3.swing.web.model.M3AutocompleteModel;
import jdk.m3.swing.web.model.M3AvatarModel;
import jdk.m3.swing.web.model.M3BadgeModel;
import jdk.m3.swing.web.model.M3BottomSheetModel;
import jdk.m3.swing.web.model.M3BreadcrumbModel;
import jdk.m3.swing.web.model.M3CalendarModel;
import jdk.m3.swing.web.model.M3CardModel;
import jdk.m3.swing.web.model.M3CarouselModel;
import jdk.m3.swing.web.model.M3CascaderModel;
import jdk.m3.swing.web.model.M3ChartModel;
import jdk.m3.swing.web.model.M3ChipModel;
import jdk.m3.swing.web.model.M3CommandPaletteModel;
import jdk.m3.swing.web.model.M3DatePickerModel;
import jdk.m3.swing.web.model.M3DateRangeModel;
import jdk.m3.swing.web.model.M3DrawerModel;
import jdk.m3.swing.web.model.M3FabModel;
import jdk.m3.swing.web.model.M3FileUploadModel;
import jdk.m3.swing.web.model.M3GalleryModel;
import jdk.m3.swing.web.model.M3GanttModel;
import jdk.m3.swing.web.model.M3HoverCardModel;
import jdk.m3.swing.web.model.M3KanbanBoardModel;
import jdk.m3.swing.web.model.M3LedGaugeModel;
import jdk.m3.swing.web.model.M3LinkModel;
import jdk.m3.swing.web.model.M3MarkdownRenderModel;
import jdk.m3.swing.web.model.M3MasonryModel;
import jdk.m3.swing.web.model.M3MessageListModel;
import jdk.m3.swing.web.model.M3NavigationModel;
import jdk.m3.swing.web.model.M3OtpInputModel;
import jdk.m3.swing.web.model.M3OverlayModel;
import jdk.m3.swing.web.model.M3PaginationModel;
import jdk.m3.swing.web.model.M3RatingModel;
import jdk.m3.swing.web.model.M3RibbonModel;
import jdk.m3.swing.web.model.M3SearchModel;
import jdk.m3.swing.web.model.M3SegmentedBarModel;
import jdk.m3.swing.web.model.M3SheetDialogModel;
import jdk.m3.swing.web.model.M3SplitButtonModel;
import jdk.m3.swing.web.model.M3StatKpiModel;
import jdk.m3.swing.web.model.M3StepperModel;
import jdk.m3.swing.web.model.M3SwipeActionsModel;
import jdk.m3.swing.web.model.M3SwitchModel;
import jdk.m3.swing.web.model.M3TagInputModel;
import jdk.m3.swing.web.model.M3TimePickerModel;
import jdk.m3.swing.web.model.M3TimelineModel;
import jdk.m3.swing.web.model.M3ToastModel;
import jdk.m3.swing.web.model.M3ToggleGroupModel;
import jdk.m3.swing.web.model.M3TourModel;
import jdk.m3.swing.web.model.M3WebModel;
import jdk.m3.swing.web.model.M3WebPaint;

public class MirroredWidgetsTest {
    private static final int COLUMNS = 400;
    private static final int LINES = 240;

    /** Widgets whose whole content has a direction; a map, a film or program text has none. */
    private static final List<Supplier<M3WebModel>> SAMPLES = List.of(
            M3AccordionModel::sample, M3AlertBannerModel::sample, M3AppBarModel::sample,
            M3AutocompleteModel::sample, M3AvatarModel::sample, M3BadgeModel::sample,
            M3BottomSheetModel::sample, M3BreadcrumbModel::sample, M3CalendarModel::sample,
            M3CardModel::sample, M3CarouselModel::sample, M3CascaderModel::sample,
            M3ChartModel::sample, M3ChipModel::sample, M3CommandPaletteModel::sample,
            M3DatePickerModel::sample, M3DateRangeModel::sample, M3DrawerModel::sample,
            M3FabModel::sample, M3FileUploadModel::sample, M3GalleryModel::sample,
            M3GanttModel::sample, M3KanbanBoardModel::sample, M3LedGaugeModel::sample,
            M3LinkModel::sample, M3MarkdownRenderModel::sample, M3MasonryModel::sample,
            M3MessageListModel::sample, M3NavigationModel::sample, M3OtpInputModel::sample,
            M3PaginationModel::sample, M3RatingModel::sample, M3RibbonModel::sample,
            M3SearchModel::sample, M3SegmentedBarModel::sample, M3SheetDialogModel::sample,
            M3SplitButtonModel::sample, M3StatKpiModel::sample, M3StepperModel::sample,
            M3SwipeActionsModel::sample, M3SwitchModel::sample, M3TagInputModel::sample,
            M3TimePickerModel::sample, M3TimelineModel::sample, M3ToastModel::sample,
            M3ToggleGroupModel::sample, () -> removable(M3ChipModel.sample()),
            () -> checked(M3SwitchModel.sample()));

    public static void main(String[] args) {
        for (Supplier<M3WebModel> sample : SAMPLES) {
            for (boolean open : new boolean[] {false, true}) {
                mirrored(filled(sample, open), filled(sample, open), open);
            }
        }
        for (int left : new int[] {0, 40, 150, 320, 390}) {
            below(M3HoverCardModel.sample(), left);
            below(M3TourModel.sample(), left);
        }
    }

    private static void same(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static M3WebModel removable(M3ChipModel model) {
        model.setRemovable(true);
        return model;
    }

    private static M3WebModel checked(M3SwitchModel model) {
        model.setState(0, CHECKED, true);
        return model;
    }

    private static M3WebModel filled(Supplier<M3WebModel> sample, boolean open) {
        M3WebModel model = sample.get();
        model.layout(COLUMNS, LINES);
        model.setState(-1, FOCUS, true);
        if (open && model.count() > 0) {
            model.setState(-1, OPEN, true);
            model.setState(0, OPEN, true);
            model.setFocus(0);
            model.layout(COLUMNS, LINES);
        }
        return model;
    }

    private static M3WebPaint paint(M3WebModel model) {
        M3WebPaint paint = new M3WebPaint();
        model.paint(paint);
        return paint;
    }

    private static void mirrored(M3WebModel model, M3WebModel twin, boolean open) {
        String what = model.concept() + (open ? ", open" : "");
        twin.setRtl(true);
        M3WebPaint paint = paint(model);
        M3WebPaint mirror = paint(twin);
        List<Integer> left = new ArrayList<>();
        for (int i = 0; i < mirror.count(); i++) {
            left.add(i);
        }
        int shadow = model.theme().shadow();
        same(paint.count(), mirror.count(), "shapes, " + what);
        for (int i = 0; i < paint.count(); i++) {
            int shape = i;
            if (!stroke(paint, i)) {
                same(true, left.removeIf(k -> matches(paint, shape, mirror, k, shadow)),
                        "mirrored " + describe(paint, i) + ", " + what);
            }
        }
        for (int x = 3; x < COLUMNS; x += 7) {
            for (int y = 2; y < LINES; y += 7) {
                same(model.hitTest(x, y), twin.hitTest(COLUMNS - 1 - x, y),
                        "item at " + x + ", " + y + ", " + what);
            }
        }
    }

    /** A slanted line is a part of a picture, as the handle of a magnifying glass. */
    private static boolean stroke(M3WebPaint paint, int i) {
        return paint.get(i, M3WebPaint.F_OP) == M3WebPaint.LINE
                && paint.get(i, M3WebPaint.F_W) > 0 && paint.get(i, M3WebPaint.F_H) > 0;
    }

    private static boolean matches(M3WebPaint a, int i, M3WebPaint b, int k, int shadow) {
        for (int field : new int[] {M3WebPaint.F_OP, M3WebPaint.F_Y, M3WebPaint.F_W,
                M3WebPaint.F_H, M3WebPaint.F_RGB}) {
            if (a.get(i, field) != b.get(k, field)) {
                return false;
            }
        }
        int x = COLUMNS - a.get(i, M3WebPaint.F_X) - a.get(i, M3WebPaint.F_W);
        // one pixel for the middle of an odd width; the light comes from the same side
        int play = a.get(i, M3WebPaint.F_RGB) == shadow ? 4 : 1;
        if (Math.abs(x - b.get(k, M3WebPaint.F_X)) > play) {
            return false;
        }
        if (a.get(i, M3WebPaint.F_OP) != M3WebPaint.TEXT) {
            return true;
        }
        int style = a.get(i, M3WebPaint.F_ARG);
        style = (style & M3WebPaint.CENTER) != 0 ? style : style ^ M3WebPaint.RIGHT;
        return style == b.get(k, M3WebPaint.F_ARG)
                && a.text(a.get(i, M3WebPaint.F_REF)).equals(b.text(b.get(k, M3WebPaint.F_REF)));
    }

    private static String describe(M3WebPaint paint, int i) {
        StringBuilder shape = new StringBuilder("shape");
        for (int field = 0; field < M3WebPaint.F_RGB; field++) {
            shape.append(' ').append(paint.get(i, field));
        }
        return paint.get(i, M3WebPaint.F_OP) != M3WebPaint.TEXT ? shape.toString()
                : shape + " '" + paint.text(paint.get(i, M3WebPaint.F_REF)) + "'";
    }

    /** The target is given in the places of the widget and is not mirrored. */
    private static void below(M3OverlayModel model, int left) {
        for (boolean rtl : new boolean[] {false, true}) {
            String what = model.concept() + " at " + left + ", rtl " + rtl;
            model.setRtl(rtl);
            model.layout(COLUMNS, LINES);
            model.setTarget(left, 20, 60, 24);
            model.open();
            while (model.isAnimating()) {
                model.tick(1000);
            }
            int x = model.itemRect(0, 0);
            int w = model.itemRect(0, 2);
            same(true, x >= 0 && x + w <= COLUMNS, "panel in the widget, " + what + ": " + x);
            same(true, x <= left + 30 && x + w > Math.min(COLUMNS, left + 30) - 1,
                    "panel below the middle of the target, " + what + ": " + x);
            if (rtl ? left + 60 >= w && left + 60 <= COLUMNS : left + w <= COLUMNS) {
                same(rtl ? left + 60 - w : left, x, "leading side, " + what);
            }
            same(true, shapes(paint(model), x, w), "surface at its item, " + what);
        }
    }

    private static boolean shapes(M3WebPaint paint, int x, int w) {
        boolean found = false;
        for (int i = 0; i < paint.count(); i++) {
            found |= paint.get(i, M3WebPaint.F_OP) == M3WebPaint.ROUND_LINE
                    && paint.get(i, M3WebPaint.F_X) == x && paint.get(i, M3WebPaint.F_W) == w;
        }
        return found;
    }
}
