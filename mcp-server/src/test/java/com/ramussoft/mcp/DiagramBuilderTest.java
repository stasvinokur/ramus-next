package com.ramussoft.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.ramussoft.common.Qualifier;
import com.ramussoft.idef0.IDEF0Plugin;
import com.ramussoft.pb.DataPlugin;
import com.ramussoft.pb.Function;
import com.ramussoft.pb.Row;
import com.ramussoft.pb.Sector;
import com.ramussoft.pb.data.negine.NSectorBorder;
import com.ramussoft.pb.idef.visual.MovingArea;
import com.ramussoft.pb.idef.visual.MovingPanel;
import com.ramussoft.pb.idef.elements.PaintSector;
import com.ramussoft.pb.print.PIDEF0painter;

/**
 * Building the context diagram from the task sheet, and finding it again afterwards.
 *
 * <p>
 * The assertion that matters is the last one: everything is written, the file is closed, and
 * a FRESH session reads the arrows back with the roles they were given. A diagram that only
 * exists in the panel that made it is not a diagram.
 */
public class DiagramBuilderTest {

    private static String realUserHome;

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @BeforeClass
    public static void redirectTheSettingsDirectory() throws Exception {
        realUserHome = System.getProperty("user.home");
        System.setProperty("user.home",
                Files.createTempDirectory("ramus-mcp-home").toString());
    }

    @AfterClass
    public static void restoreTheSettingsDirectory() {
        if (realUserHome != null)
            System.setProperty("user.home", realUserHome);
    }

    @Test
    public void buildsTheContextDiagramAndFindsItAgain() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());

        // Not the temporary folder: a diagram is judged by looking at it, and a picture
        // deleted when the test ends cannot be looked at. This one stays under build/.
        File output = new File("build/diagram-builder");
        output.mkdirs();
        File file = new File(output, "context.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Формирование Технического проекта (ТП)", -1);
            DataPlugin plugin = session.getDataPlugin(model);

            DiagramBuilder builder = new DiagramBuilder(session, model,
                    plugin.getBaseFunction());
            Function a0 = builder.addActivity("Формирование Технического проекта (ТП)",
                    null, null);

            arrive(builder, a0, "Утверждённое ТЗ", "input");
            arrive(builder, a0, "Уточняющие данные", "input");
            arrive(builder, a0, "Утверждённый эскиз проекта", "input");
            arrive(builder, a0, "Стандарт", "control");
            arrive(builder, a0, "Программист", "mechanism");
            arrive(builder, a0, "Бизнес-аналитик", "mechanism");
            arrive(builder, a0, "Проектировщик", "mechanism");
            builder.addArrow("Технический проект",
                    DiagramBuilder.End.on(a0, MovingPanel.RIGHT),
                    DiagramBuilder.End.frame(MovingPanel.RIGHT));

            builder.commit();
            session.save();
        }

        // A fresh session: nothing of the panel that built it survives here.
        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function base = plugin.getBaseFunction();

            List<Function> boxes = new ArrayList<>();
            for (Row row : plugin.getChilds(base, true))
                if (row instanceof Function)
                    boxes.add((Function) row);
            assertEquals("one activity on the context diagram", 1, boxes.size());
            assertEquals("Формирование Технического проекта (ТП)", boxes.get(0).getName());

            List<String> inputs = new ArrayList<>();
            List<String> controls = new ArrayList<>();
            List<String> mechanisms = new ArrayList<>();
            List<String> outputs = new ArrayList<>();
            for (Sector sector : base.getSectors()) {
                collect(sector.getStart(), sector, inputs, controls, mechanisms, outputs);
                collect(sector.getEnd(), sector, inputs, controls, mechanisms, outputs);
            }

            System.err.println("inputs:     " + inputs);
            System.err.println("controls:   " + controls);
            System.err.println("mechanisms: " + mechanisms);
            System.err.println("outputs:    " + outputs);

            assertEquals("three inputs", 3, inputs.size());
            assertEquals("one control", 1, controls.size());
            assertEquals("three mechanisms", 3, mechanisms.size());
            assertEquals("one output", 1, outputs.size());
            assertTrue(inputs.contains("Утверждённое ТЗ"));
            assertTrue(controls.contains("Стандарт"));
            assertTrue(mechanisms.contains("Бизнес-аналитик"));
            assertTrue(outputs.contains("Технический проект"));

            // And it draws. An empty picture is what a broken visual blob looks like.
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            new PIDEF0painter(base, new Dimension(1600, 1200), plugin)
                    .writeToStream(png, PIDEF0painter.PNG_FORMAT);
            assertTrue("the diagram renders", png.size() > 10000);
            File picture = new File(output, "context.png");
            Files.write(picture.toPath(), png.toByteArray());
            System.err.println("png bytes: " + png.size());
            System.err.println("png at:    " + picture.getAbsolutePath());
            System.err.println("rsf at:    " + file.getAbsolutePath());
        }
    }

    /**
     * Decomposing: the arrows of the diagram above arrive here as stubs with one end loose,
     * and drawing them again has to connect those rather than add a second copy of each.
     */
    @Test
    public void aDecompositionConnectsTheArrowsItInherits() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());

        File file = new File(folder.getRoot(), "decomposed.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Модель", -1);
            DataPlugin plugin = session.getDataPlugin(model);

            DiagramBuilder context = new DiagramBuilder(session, model,
                    plugin.getBaseFunction());
            Function a0 = context.addActivity("Работа", null, null);
            context.addArrow("Заявка", DiagramBuilder.End.frame(MovingPanel.LEFT),
                    DiagramBuilder.End.on(a0, MovingPanel.LEFT));
            context.addArrow("Результат", DiagramBuilder.End.on(a0, MovingPanel.RIGHT),
                    DiagramBuilder.End.frame(MovingPanel.RIGHT));
            context.commit();

            // A new builder, as every tool call gets: the stub is found in the model rather
            // than remembered from the call that made it.
            DiagramBuilder below = new DiagramBuilder(session, model, a0);
            Function a1 = below.addActivity("Приём", null, null);
            Function a2 = below.addActivity("Исполнение", null, null);
            below.addArrow("Заявка", DiagramBuilder.End.frame(MovingPanel.LEFT),
                    DiagramBuilder.End.on(a1, MovingPanel.LEFT));
            below.addArrow("Принятая заявка", DiagramBuilder.End.on(a1, MovingPanel.RIGHT),
                    DiagramBuilder.End.on(a2, MovingPanel.LEFT));
            below.addArrow("Результат", DiagramBuilder.End.on(a2, MovingPanel.RIGHT),
                    DiagramBuilder.End.frame(MovingPanel.RIGHT));
            below.commit();
            session.save();
        }

        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function a0 = (Function) plugin.getChilds(plugin.getBaseFunction(), true).get(0);

            int loose = 0;
            List<String> names = new ArrayList<>();
            for (Sector sector : a0.getSectors()) {
                names.add(sector.getName());
                if (sector.getStart().getFunction() == null
                        && sector.getStart().getBorderType() < 0)
                    loose++;
                if (sector.getEnd().getFunction() == null
                        && sector.getEnd().getBorderType() < 0)
                    loose++;
            }
            System.err.println("the child diagram holds: " + names);

            assertEquals("one arrow per name, no second copy of the inherited ones",
                    1, java.util.Collections.frequency(names, "Заявка"));
            assertEquals(1, java.util.Collections.frequency(names, "Результат"));
            assertEquals("nothing left dangling", 0, loose);

            // And one stream, not one per drawing of it: the same name on two diagrams is
            // how a model says the same thing flows through both, and it is what the report
            // queries follow.
            int streams = 0;
            for (Row row : plugin.getRecChilds(plugin.getBaseStream(), true))
                if ("Заявка".equals(row.getName()))
                    streams++;
            assertEquals("the arrow drawn on both levels is one stream", 1, streams);
        }
    }

    @Test
    public void dfdReferenceKeepsInheritedLinksAndDefaultLabelStyleAfterReopen() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        File file = new File(folder.getRoot(), "dfd.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Orders", MovingArea.DIAGRAM_TYPE_DFD);
            DataPlugin plugin = session.getDataPlugin(model);
            DiagramBuilder upper = new DiagramBuilder(session, model, plugin.getBaseFunction());
            Function process = upper.addActivity("Accept orders", 350.0, 130.0);
            Function customer = createReference(upper);
            upper.addArrow("Order", DiagramBuilder.End.on(customer, MovingPanel.RIGHT),
                    DiagramBuilder.End.on(process, MovingPanel.LEFT));
            upper.addArrow("Receipt", DiagramBuilder.End.on(process, MovingPanel.LEFT),
                    DiagramBuilder.End.on(customer, MovingPanel.RIGHT));
            upper.commit();

            DiagramBuilder lower = new DiagramBuilder(session, model, process);
            Function intake = lower.addActivity("Register order", 350.0, 130.0);
            Function customerReference = createReference(lower);
            lower.commit();
            lower = new DiagramBuilder(session, model, process);
            lower.addArrow("Order", DiagramBuilder.End.on(customerReference, MovingPanel.RIGHT),
                    DiagramBuilder.End.on(intake, MovingPanel.LEFT), null, null, null, null, null, true);
            lower.addArrow("Receipt", DiagramBuilder.End.on(intake, MovingPanel.LEFT),
                    DiagramBuilder.End.on(customerReference, MovingPanel.RIGHT), null, null, null,
                    null, null, true);
            lower.commit();
            session.save();
        }

        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function base = plugin.getBaseFunction();
            DiagramGeometry upper = DiagramGeometry.read(plugin, base);
            PaintSector upperOrder = upper.arrowNamed("Order");
            PaintSector upperReceipt = upper.arrowNamed("Receipt");
            Function process = upperOrder.getSector().getEnd().getFunction();
            DiagramGeometry lower = DiagramGeometry.read(plugin, process);
            PaintSector order = lower.arrowNamed("Order");
            PaintSector receipt = lower.arrowNamed("Receipt");

            assertEquals(2, lower.sectors().size());
            assertSame(upperOrder.getSector().getEnd().getCrosspoint(),
                    order.getSector().getStart().getCrosspoint());
            assertSame(upperReceipt.getSector().getStart().getCrosspoint(),
                    receipt.getSector().getEnd().getCrosspoint());
            for (PaintSector paint : List.of(upperOrder, upperReceipt, order, receipt)) {
                assertFalse(paint.isPart());
                assertFalse(paint.isShowTilda());
                assertEquals(8, paint.getFont().getSize());
                assertNotNull(paint.getText());
            }
        }
    }

    private static Function createReference(DiagramBuilder builder) {
        Function reference = builder.getArea().createFunctionalObject(
                50, 130, Function.TYPE_EXTERNAL_REFERENCE, builder.getParent());
        reference.setName("Customer");
        reference.setBounds(new com.dsoft.pb.types.FRectangle(50, 130, 112, 54));
        return reference;
    }

    /**
     * Taking things off a diagram again. The arrows of a removed box have to go with it: one
     * left pointing at a box that is not there is the corruption that opens as an empty page.
     */
    @Test
    public void removingAnActivityTakesItsArrowsWithIt() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());

        File file = new File(folder.getRoot(), "removed.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Модель", -1);
            DataPlugin plugin = session.getDataPlugin(model);

            DiagramBuilder context = new DiagramBuilder(session, model,
                    plugin.getBaseFunction());
            Function a0 = context.addActivity("Работа", null, null);
            context.commit();

            DiagramBuilder below = new DiagramBuilder(session, model, a0);
            Function a1 = below.addActivity("Приём", null, null);
            Function a2 = below.addActivity("Исполнение", null, null);
            below.addArrow("Заявка", DiagramBuilder.End.frame(MovingPanel.LEFT),
                    DiagramBuilder.End.on(a1, MovingPanel.LEFT));
            below.addArrow("Принятая заявка", DiagramBuilder.End.on(a1, MovingPanel.RIGHT),
                    DiagramBuilder.End.on(a2, MovingPanel.LEFT));
            below.addArrow("Результат", DiagramBuilder.End.on(a2, MovingPanel.RIGHT),
                    DiagramBuilder.End.frame(MovingPanel.RIGHT));
            // Touches only the box that stays, so it is what proves the removal took the
            // arrows of one box and not simply all of them.
            below.addArrow("Отчёт", DiagramBuilder.End.on(a1, MovingPanel.RIGHT),
                    DiagramBuilder.End.frame(MovingPanel.RIGHT));
            below.commit();

            DiagramBuilder editing = new DiagramBuilder(session, model, a0);
            assertEquals(1, editing.removeArrow("Заявка"));
            editing.removeActivity(a2);
            editing.commit();
            session.save();
        }

        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function a0 = (Function) plugin.getChilds(plugin.getBaseFunction(), true).get(0);

            List<String> left = new ArrayList<>();
            for (Row row : plugin.getChilds(a0, true))
                if (row instanceof Function)
                    left.add(row.getName());
            assertEquals("only the box that was not removed", List.of("Приём"), left);

            List<String> arrows = new ArrayList<>();
            for (Sector sector : a0.getSectors()) {
                arrows.add(sector.getName());
                for (NSectorBorder border : new NSectorBorder[]{sector.getStart(),
                        sector.getEnd()})
                    if (border.getFunction() != null)
                        assertTrue("an arrow still points at a box that was removed",
                                plugin.getChilds(a0, true).contains(border.getFunction()));
            }
            System.err.println("after removing: " + arrows);
            assertTrue("the removed arrow is gone", !arrows.contains("Заявка"));
            assertTrue("the arrows of the removed box went with it",
                    !arrows.contains("Принятая заявка") && !arrows.contains("Результат"));
            assertTrue("the arrow of the box that stayed is still there",
                    arrows.contains("Отчёт"));

            // And it still draws: the check that catches a diagram left in pieces.
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            new PIDEF0painter(a0, new Dimension(1600, 1200), plugin)
                    .writeToStream(png, PIDEF0painter.PNG_FORMAT);
            assertTrue("the diagram still renders", png.size() > 10000);
        }
    }

    /**
     * The name of an arrow, its zig-zag and the size it is written in all have to be IN the
     * file. None of them were: the label was never made, so nothing about it was saved, and
     * the panel invented one at the middle of the line on every open - which is what printed
     * three names in one place. The font matters for the same reason: without it the reader's
     * own setting is used and every label is re-measured and re-centred.
     */
    @Test
    public void anArrowKeepsItsName_itsTildeAndItsFont() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());

        File file = new File(folder.getRoot(), "named.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Модель", -1);
            DataPlugin plugin = session.getDataPlugin(model);
            DiagramBuilder context = new DiagramBuilder(session, model,
                    plugin.getBaseFunction());
            Function a0 = context.addActivity("Работа", null, null);
            context.addArrow("Заявка", DiagramBuilder.End.frame(MovingPanel.LEFT),
                    DiagramBuilder.End.on(a0, MovingPanel.LEFT), null, null, 8, null);
            context.setArrow("Заявка", null, null, null, true, null, null);
            context.commit();
            session.save();
        }

        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function base = plugin.getBaseFunction();

            // Read the way the application reads it, not by poking at the row: the panel is
            // what decides where a label ends up, and it is the thing that used to move it.
            com.ramussoft.pb.idef.visual.MovingArea area = PIDEF0painter.createMovingArea(
                    new Dimension(1600, 1200), plugin, base);
            area.setActiveFunction(base);

            com.ramussoft.pb.idef.elements.PaintSector arrow = null;
            for (com.ramussoft.pb.idef.elements.PaintSector paint
                    : area.getRefactor().getSectors())
                if (paint.getSector() != null && "Заявка".equals(paint.getSector().getName()))
                    arrow = paint;
            assertTrue("the arrow is there", arrow != null);
            assertTrue("it has a tilde", arrow.isShowTilda());
            assertEquals("written in the size it was given", 8, arrow.getFont().getSize());

            com.ramussoft.pb.idef.visual.MovingLabel label = arrow.getText();
            assertTrue("it has a name of its own", label != null);
            // The failure this pins: with nothing stored, the label is manufactured at the
            // middle of the line, which is where all of them used to end up.
            com.dsoft.pb.types.FloatPoint middle = arrow.getTildaPoint();
            assertTrue("the name is off the line, not on it",
                    Math.abs(label.getBounds().getY() - middle.getY()) > 2);
        }
    }

    /**
     * One flow reaching three activities is one arrow that forks, not three arrows that share
     * a name. The difference is in the model: a fork is crosspoints and one stream element, and
     * a report reading it sees one thing arriving in three places.
     */
    @Test
    public void oneArrowCanBranchToSeveralActivities() throws Exception {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());

        File file = new File(folder.getRoot(), "branched.rsf");

        try (ModelSession session = ModelSession.createNew(file)) {
            Qualifier model = session.addModel("Модель", -1);
            DataPlugin plugin = session.getDataPlugin(model);

            DiagramBuilder context = new DiagramBuilder(session, model,
                    plugin.getBaseFunction());
            Function a0 = context.addActivity("Работа", null, null);
            context.commit();

            DiagramBuilder below = new DiagramBuilder(session, model, a0);
            Function a1 = below.addActivity("Первое", null, null);
            Function a2 = below.addActivity("Второе", null, null);
            Function a3 = below.addActivity("Третье", null, null);
            below.addArrow("Правило", DiagramBuilder.End.frame(MovingPanel.TOP),
                    DiagramBuilder.End.on(a1, MovingPanel.TOP));
            below.branch("Правило", DiagramBuilder.End.on(a2, MovingPanel.TOP), false);
            below.branch("Правило", DiagramBuilder.End.on(a3, MovingPanel.TOP), false);
            below.commit();
            session.save();
        }

        try (ModelSession session = new ModelSession(file, true)) {
            Qualifier model = IDEF0Plugin.getBaseQualifiers(session.getEngine()).get(0);
            DataPlugin plugin = session.getDataPlugin(model);
            Function a0 = (Function) plugin.getChilds(plugin.getBaseFunction(), true).get(0);

            List<String> streams = new ArrayList<>();
            for (Row row : plugin.getRecChilds(plugin.getBaseStream(), true))
                if ("Правило".equals(row.getName()))
                    streams.add(row.getName());
            assertEquals("a branch is the same flow, so there is one stream", 1,
                    streams.size());

            // Every leaf reaches a box as a control, and the trunk segments join them.
            int leaves = 0;
            int joints = 0;
            for (Sector sector : a0.getSectors()) {
                if (!"Правило".equals(sector.getName()))
                    continue;
                for (NSectorBorder border : new NSectorBorder[]{sector.getStart(),
                        sector.getEnd()}) {
                    if (border.getFunction() != null) {
                        leaves++;
                        assertEquals("a branch of a control is a control",
                                MovingPanel.TOP, border.getFunctionType());
                    } else if (border.getFunction() == null && border.getBorderType() < 0)
                        joints++;
                }
            }
            assertEquals("one end on each of the three activities", 3, leaves);
            assertTrue("the segments are joined at crosspoints, not left loose", joints >= 4);
        }
    }

    /** An arrow that arrives at the activity: the frame is the start, the box is the end. */
    private void arrive(DiagramBuilder builder, Function activity, String name, String role) {
        int side = DiagramBuilder.roleOf(role);
        builder.addArrow(name, DiagramBuilder.End.frame(side),
                DiagramBuilder.End.on(activity, side));
    }

    private void collect(NSectorBorder border, Sector sector, List<String> inputs,
                         List<String> controls, List<String> mechanisms,
                         List<String> outputs) {
        if (border == null || border.getFunction() == null)
            return;
        String name = sector.getName();
        if (name == null || name.isEmpty())
            return;
        switch (border.getFunctionType()) {
            case MovingPanel.LEFT:
                inputs.add(name);
                break;
            case MovingPanel.TOP:
                controls.add(name);
                break;
            case MovingPanel.BOTTOM:
                mechanisms.add(name);
                break;
            case MovingPanel.RIGHT:
                outputs.add(name);
                break;
            default:
                break;
        }
    }
}
