package com.ramussoft.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.server.McpSyncServer;

import com.ramussoft.common.Qualifier;
import com.ramussoft.common.journal.Journaled;
import com.ramussoft.common.Engine;
import com.ramussoft.common.Attribute;
import com.ramussoft.database.common.RowSet;
import com.dsoft.pb.types.FRectangle;
import com.ramussoft.pb.idef.visual.MovingArea;
import com.ramussoft.pb.DataPlugin;
import com.ramussoft.pb.Function;
import com.ramussoft.pb.Sector;
import com.ramussoft.pb.data.negine.NSectorBorder;

/**
 * Drawing: the boxes on a diagram and the arrows between them.
 *
 * <p>
 * Separate from {@link WriteTools} because the danger is different. Editing a catalog changes
 * a value; changing a diagram rewrites the visual data of a whole diagram at once, and getting
 * that wrong is how a model comes back with an empty page. Nothing here writes that data
 * itself - {@link DiagramBuilder} drives the same panel the application draws with, which is
 * the only thing that has ever produced a diagram this program can read.
 */
final class DrawTools {

    static void register(McpSyncServer server, Json json, Workspace workspace) {
        if (workspace.isReadOnly())
            return;

        Tools.addTool(server, json, "add_activity",
                "Adds a process to a diagram, or an external entity or data store when kind is set for a DFD. The diagram is the decomposition of the "
                        + "activity you name as the parent - leave it out for the top of the "
                        + "model. Position is optional: without one the boxes step down the "
                        + "diagonal, the way an IDEF0 diagram is laid out. An IDEF0 context "
                        + "diagram holds exactly one activity; the second one goes inside it. "
                        + "Held in memory until you call save.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"kind\":{\"type\":\"string\",\"enum\":[\"process\",\"external\",\"store\"]},"
                        + "\"width\":{\"type\":\"number\"},\"height\":{\"type\":\"number\"},"
                        + "\"name\":{\"type\":\"string\",\"description\":\"What the activity "
                        + "does - a verb phrase, as IDEF0 asks.\"},"
                        + "\"parent\":{\"type\":\"integer\",\"description\":\""
                        + DiagramTools.SHEET + "\"},"
                        + "\"x\":{\"type\":\"number\",\"description\":\"Left edge, in "
                        + "diagram units. The page is 800 by 444 with a 7-unit margin, so "
                        + "the drawable area runs 7..793 across and 7..437 down; "
                        + "get_diagram with include_geometry reports it. Optional.\"},"
                        + "\"y\":{\"type\":\"number\",\"description\":\"Top edge, in the "
                        + "same units. Optional.\"},"
                        + "\"font_size\":{\"type\":\"integer\",\"description\":\"Point size "
                        + "of the name inside the box. Defaults to the Ramus font for the box type; the box is sized to fit "
                        + "the name at whatever size you give.\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"name\"]}",
                (request) -> addActivity(workspace.current(), request));

        Tools.addTool(server, json, "set_activity",
                "Changes an activity that is already on a diagram: its name, where it sits, "
                        + "how big it is. Only what you name is touched. Held in memory until "
                        + "you call save.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"activity\":{\"type\":\"integer\",\"description\":\""
                        + DiagramTools.BOX + "\"},"
                        + "\"name\":{\"type\":\"string\"},"
                        + "\"x\":{\"type\":\"number\"},"
                        + "\"y\":{\"type\":\"number\"},"
                        + "\"width\":{\"type\":\"number\"},"
                        + "\"height\":{\"type\":\"number\"},"
                        + "\"font_size\":{\"type\":\"integer\",\"description\":\"Point size "
                        + "of the name. The box is refitted to it unless you also give a "
                        + "size.\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"activity\"]}",
                (request) -> setActivity(workspace.current(), request));

        Tools.addTool(server, json, "add_arrow",
                "Draws an arrow and names it. Each end is one of three things: an activity "
                        + "with the role the arrow plays there - {\"activity\": 12, \"role\": "
                        + "\"input\"} - the edge of the page, {\"border\": true}, which is how "
                        + "anything from outside the diagram arrives, or an arrow already on "
                        + "the diagram, {\"arrow\": \"Standard\"}, which BRANCHES that arrow "
                        + "so the same flow reaches one more activity. An arrow leaves an "
                        + "output and arrives at an input, a control or a mechanism, so "
                        + "\"from\" takes the output end. A border end needs no side: it "
                        + "takes the one that matches the other end. Two arrows given the "
                        + "same name carry the same thing, which is how one flow crosses "
                        + "several diagrams - but on ONE diagram, use a branch rather than a "
                        + "second arrow of the same name. The name is placed clear of the "
                        + "line without a tilde; give label_x and label_y to put it somewhere "
                        + "else, and label_width to say how wide it may run before it wraps. "
                        + "DFD endpoints take side (left, right, top, bottom); position is a fraction along that side. "
                        + "Use via for orthogonal bend coordinates and replace_inherited to replace a loose DFD continuation of the same stream. "
                        + "Held in memory until you call save.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"name\":{\"type\":\"string\",\"description\":\"What flows along "
                        + "the arrow - a noun phrase. For a branch, the name of the arrow "
                        + "being branched.\"},"
                        + "\"from\":{\"type\":\"object\",\"description\":\"Where the arrow "
                        + "starts.\",\"properties\":{"
                        + "\"side\":{\"type\":\"string\",\"enum\":[\"left\",\"right\",\"top\",\"bottom\"]},"
                        + "\"position\":{\"type\":\"number\",\"minimum\":0,\"maximum\":1},"
                        + "\"activity\":{\"type\":\"integer\"},"
                        + "\"role\":{\"type\":\"string\",\"enum\":[\"output\",\"input\","
                        + "\"control\",\"mechanism\"]},"
                        + "\"border\":{\"type\":\"boolean\"},"
                        + "\"arrow\":{\"type\":\"string\",\"description\":\"Branch off this "
                        + "arrow instead of starting a new one.\"}}},"
                        + "\"to\":{\"type\":\"object\",\"description\":\"Where it ends.\","
                        + "\"properties\":{"
                        + "\"side\":{\"type\":\"string\",\"enum\":[\"left\",\"right\",\"top\",\"bottom\"]},"
                        + "\"position\":{\"type\":\"number\",\"minimum\":0,\"maximum\":1},"
                        + "\"activity\":{\"type\":\"integer\"},"
                        + "\"role\":{\"type\":\"string\",\"enum\":[\"output\",\"input\","
                        + "\"control\",\"mechanism\"]},"
                        + "\"border\":{\"type\":\"boolean\"},"
                        + "\"arrow\":{\"type\":\"string\",\"description\":\"Merge into this "
                        + "arrow instead of ending somewhere new.\"}}},"
                        + "\"via\":{\"type\":\"array\",\"items\":{\"type\":\"array\",\"minItems\":2,\"maxItems\":2,\"items\":{\"type\":\"number\"}}},"
                        + "\"replace_inherited\":{\"type\":\"boolean\"},"
                        + "\"label_x\":{\"type\":\"number\",\"description\":\"Where to put the "
                        + "name. Optional; placed beside the arrow when left out.\"},"
                        + "\"label_y\":{\"type\":\"number\"},"
                        + "\"font_size\":{\"type\":\"integer\",\"description\":\"Point size of "
                        + "the name. Defaults to the Ramus arrow font.\"},"
                        + "\"label_width\":{\"type\":\"number\",\"description\":\"How wide "
                        + "the name may run before it wraps onto another line, in diagram "
                        + "units. Default 200. Narrow it where the arrows are close "
                        + "together; widen it to keep a long name on one line.\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"name\",\"from\",\"to\"]}",
                (request) -> addArrow(workspace.current(), request));

        Tools.addTool(server, json, "link_dfd_flow",
                "Connects existing segments of the same stream across a DFD decomposition. "
                        + "Choose the decomposed activity ID and the direction at that activity. "
                        + "The child segment must reach the page frame, an external entity or a data store. "
                        + "The route and label stay in place. The result is held in memory until save.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"activity\":{\"type\":\"integer\"},"
                        + "\"name\":{\"type\":\"string\"},"
                        + "\"direction\":{\"type\":\"string\",\"enum\":[\"input\",\"output\"]},"
                        + "\"model\":{\"type\":\"string\"}},"
                        + "\"required\":[\"activity\",\"name\",\"direction\"]}",
                (request) -> linkDfdFlow(workspace.current(), request));

        Tools.addTool(server, json, "set_arrow",
                "Changes an arrow already drawn: renames it, moves its name, turns its tilde "
                        + "- the zig-zag joining the name to the line - on or off, changes "
                        + "the size the name is written in, or the width it wraps at. Only "
                        + "what you name is touched.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"name\":{\"type\":\"string\",\"description\":\"The arrow's "
                        + "name now.\"},"
                        + "\"segment_id\":{\"type\":\"integer\",\"description\":\"An arrow segment id from list_arrows. Use it when multiple arrows have the same name on the sheet.\"},"
                        + "\"new_name\":{\"type\":\"string\",\"description\":\"What to call "
                        + "it instead. An existing name makes it the same flow as that "
                        + "one.\"},"
                        + "\"label_x\":{\"type\":\"number\",\"description\":\"Where to put "
                        + "the name.\"},"
                        + "\"label_y\":{\"type\":\"number\"},"
                        + "\"tilde\":{\"type\":\"boolean\",\"description\":\"Whether to draw "
                        + "the zig-zag from the name to the line.\"},"
                        + "\"font_size\":{\"type\":\"integer\"},"
                        + "\"label_width\":{\"type\":\"number\",\"description\":\"How wide "
                        + "the name may run before it wraps onto another line, in diagram "
                        + "units. Default 200. Narrow it where the arrows are close "
                        + "together; widen it to keep a long name on one line.\"},"
                        + "\"diagram\":{\"type\":\"integer\",\"description\":\""
                        + DiagramTools.SHEET + "\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"name\"]}",
                (request) -> setArrow(workspace.current(), request));

        Tools.addTool(server, json, "remove_arrow",
                "Removes an arrow from a diagram by name. Say which diagram it is on - the "
                        + "activity whose decomposition it belongs to - or name one of the "
                        + "activities it touches. The stream itself stays in the catalog, so "
                        + "the same name can be drawn again.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"name\":{\"type\":\"string\",\"description\":\"The arrow's name.\"},"
                        + "\"diagram\":{\"type\":\"integer\",\"description\":\""
                        + DiagramTools.SHEET + "\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"name\"]}",
                (request) -> removeArrow(workspace.current(), request));

        Tools.addTool(server, json, "remove_activity",
                "Removes an activity from its diagram, together with everything below it - "
                        + "its decomposition, and the arrows attached to it. This is not a "
                        + "small change: check get_diagram first.",
                "{\"type\":\"object\",\"properties\":{"
                        + "\"activity\":{\"type\":\"integer\",\"description\":\""
                        + DiagramTools.BOX + "\"},"
                        + "\"model\":{\"type\":\"string\",\"description\":\"The model's name "
                        + "or id. May be omitted when the file holds only one.\"}},"
                        + "\"required\":[\"activity\"]}",
                (request) -> removeActivity(workspace.current(), request));
    }

    // ------------------------------------------------------------------ tools

    private static Object addActivity(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function parent = DiagramTools.sheetOf(plugin, model, request, "parent");
        String name = Json.string(request, "name");

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parent);
            String kind = (String) request.getOrDefault("kind", "process");
            Double x = number(request, "x"), y = number(request, "y");
            Double width = number(request, "width"), height = number(request, "height");
            if ((width != null && !(width > 0)) || (height != null && !(height > 0)))
                throw new IllegalArgumentException("width and height must be positive.");
            Function added;
            if (kind.equals("process")) {
                added = builder.addActivity(name, x, y, fontSize(request));
            } else {
                if (parent.getDecompositionType() != MovingArea.DIAGRAM_TYPE_DFD)
                    throw new IllegalArgumentException("Only a DFD can contain these elements.");
                int type = switch (kind) {
                    case "external" -> Function.TYPE_EXTERNAL_REFERENCE;
                    case "store" -> Function.TYPE_DATA_STORE;
                    default -> throw new IllegalArgumentException("Unknown DFD kind " + kind);
                };
                if (x == null || y == null)
                    throw new IllegalArgumentException("An external entity or data store needs x and y.");
                added = builder.getArea().createFunctionalObject(x, y, type, parent);
                if (width == null)
                    width = 112.0;
                if (height == null)
                    height = type == Function.TYPE_EXTERNAL_REFERENCE ? 54.0 : 35.0;
                added.setName(name);
                added.setLink(entityElement(session, kind, name));
                if (fontSize(request) != null)
                    added.setFont(added.getFont().deriveFont(fontSize(request).floatValue()));
            }
            if (width != null || height != null) {
                FRectangle rect = added.getBounds();
                added.setBounds(new FRectangle(rect.getX(), rect.getY(),
                        width == null ? rect.getWidth() : width,
                        height == null ? rect.getHeight() : height));
            }
            builder.commit();
            return Map.of("added", describe(added));
        });
    }

    private static long entityElement(ModelSession session, String kind, String name) {
        Engine engine = session.getEngine();
        String catalogName = kind.equals("external") ? "Внешние сущности" : "Хранилища данных";
        Qualifier catalog = engine.getQualifiers().stream()
                .filter(item -> catalogName.equals(item.getName())).findFirst().orElse(null);
        Attribute attribute = session.nameAttribute();
        if (catalog == null) {
            catalog = engine.createQualifier();
            catalog.setName(catalogName);
            if (!catalog.getAttributes().contains(attribute))
                catalog.getAttributes().add(attribute);
            catalog.setAttributeForName(attribute.getId());
            engine.updateQualifier(catalog);
        }
        for (var entry : engine.getElements(catalog, List.of(attribute)).entrySet())
            if (name.equals(entry.getValue()[0]))
                return entry.getKey().getId();
        RowSet rows = new RowSet(engine, catalog, new Attribute[]{});
        try {
            var row = rows.createRow(null);
            row.setName(name);
            return row.getElement().getId();
        } finally {
            rows.close();
        }
    }

    private static Object setActivity(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function function = activity(plugin, Json.integer(request, "activity", -1), model);

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parentOf(function));
            builder.setActivity(function, request.get("name") == null
                            ? null : request.get("name").toString(),
                    number(request, "x"), number(request, "y"),
                    number(request, "width"), number(request, "height"),
                    fontSize(request));
            builder.commit();
            return Map.of("changed", describe(function));
        });
    }

    private static Object addArrow(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        String name = Json.string(request, "name");

        Map<String, Object> from = end(request, "from");
        Map<String, Object> to = end(request, "to");
        Function fromActivity = endActivity(plugin, model, from);
        Function toActivity = endActivity(plugin, model, to);

        // One end naming an arrow means a branch of that arrow rather than a new one. It is
        // the same flow reaching one more place, which is a fork in the model and not a
        // second arrow that happens to share a name.
        Object fromArrow = from.get("arrow");
        Object toArrow = to.get("arrow");
        if (fromArrow != null || toArrow != null)
            return branch(session, model, request, name,
                    fromArrow != null ? fromArrow.toString() : toArrow.toString(),
                    fromArrow != null ? to : from, fromArrow == null);

        if (fromActivity == null && toActivity == null)
            throw new IllegalArgumentException("An arrow needs at least one end on an "
                    + "activity: both ends cannot be the border of the page.");

        // The diagram an arrow belongs to is the one both its ends are on, which is the
        // decomposition of their common parent. Saying it this way means an agent never has
        // to name the diagram - naming the activities already did.
        Function parent = parentOf(fromActivity == null ? toActivity : fromActivity);
        if (fromActivity != null && toActivity != null
                && !parent.equals(parentOf(toActivity)))
            throw new IllegalArgumentException("\"" + fromActivity.getName() + "\" and \""
                    + toActivity.getName() + "\" are on different diagrams, so an arrow "
                    + "cannot join them. An arrow that leaves one diagram ends at the "
                    + "border of the page.");

        int fromSide = side(from, "from", fromActivity, true);
        int toSide = side(to, "to", toActivity, false);
        // A border end takes the side that matches the other end, so an input arriving from
        // outside comes in on the left, a control from the top, and nobody has to say so.
        DiagramBuilder.End start = fromActivity == null
                ? DiagramBuilder.End.frame(toSide)
                : DiagramBuilder.End.on(fromActivity, fromSide, endpointPosition(from));
        DiagramBuilder.End finish = toActivity == null
                ? DiagramBuilder.End.frame(fromSide)
                : DiagramBuilder.End.on(toActivity, toSide, endpointPosition(to));

        List<double[]> bends = waypoints(request.get("via"));
        boolean replaceInherited = Json.bool(request, "replace_inherited", false);
        if ((bends != null || replaceInherited)
                && (parent.getDecompositionType() != MovingArea.DIAGRAM_TYPE_DFD
                    || fromActivity == null || toActivity == null))
            throw new IllegalArgumentException("via and replace_inherited require two endpoints on a DFD.");
        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parent);
            builder.addArrow(name, start, finish, number(request, "label_x"),
                    number(request, "label_y"), fontSize(request),
                    number(request, "label_width"), bends, replaceInherited);
            builder.commit();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("added", name);
            result.put("diagram", describe(parent));
            return result;
        });
    }

    /**
     * The same flow reaching one more activity: a branch of an arrow already drawn.
     *
     * @param leaving whether the activity is where the new segment starts, which makes this a
     *                merge into the arrow rather than a branch off it.
     */
    private static Object branch(ModelSession session, Qualifier model,
                                 Map<String, Object> request, String name, String arrow,
                                 Map<String, Object> other, boolean leaving) throws Exception {
        DataPlugin plugin = session.getDataPlugin(model);
        Function activity = endActivity(plugin, model, other);
        if (activity == null)
            throw new IllegalArgumentException("A branch runs from an arrow to an activity, "
                    + "so the other end has to name one. Both ends cannot be arrows, and a "
                    + "branch to the border of the page is not a branch.");
        if (!name.trim().equals(arrow.trim()))
            throw new IllegalArgumentException("A branch carries the same thing as the arrow "
                    + "it leaves, so it has the same name. \"" + name + "\" and \"" + arrow
                    + "\" differ - draw a separate arrow instead.");

        int side = side(other, leaving ? "from" : "to", activity, leaving);
        Function parent = parentOf(activity);

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parent);
            builder.branch(arrow, DiagramBuilder.End.on(activity, side), leaving);
            builder.commit();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put(leaving ? "merged_into" : "branched", arrow);
            result.put("reaches", describe(activity));
            result.put("diagram", describe(parent));
            return result;
        });
    }

    /** The size to write an arrow's name in, if the agent asked for one. */
    private static Integer fontSize(Map<String, Object> request) {
        Double size = number(request, "font_size");
        if (size == null)
            return null;
        int value = (int) Math.round(size);
        if (value < 4 || value > 72)
            throw new IllegalArgumentException("\"font_size\" is a point size; " + value
                    + " is not one. Diagrams use eight to twelve.");
        return value;
    }

    private static Object setArrow(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function parent = DiagramTools.sheetOf(plugin, model, request, "diagram");
        String name = Json.string(request, "name");
        Object newName = request.get("new_name");
        Object tilde = request.get("tilde");

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parent);
            Long segmentId = request.get("segment_id") == null
                    ? null : (long) Json.integer(request, "segment_id", -1);
            builder.setArrow(name, segmentId, newName == null ? null : newName.toString(),
                    number(request, "label_x"), number(request, "label_y"),
                    tilde == null ? null : Boolean.valueOf(tilde.toString()),
                    fontSize(request), number(request, "label_width"));
            builder.commit();
            return Map.of("changed", newName == null ? name : newName.toString(),
                    "diagram", describe(parent));
        });
    }

    private static Object removeArrow(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function parent = DiagramTools.sheetOf(plugin, model, request, "diagram");
        String name = Json.string(request, "name");

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parent);
            int removed = builder.removeArrow(name);
            builder.commit();
            return Map.of("removed", removed, "arrow", name,
                    "diagram", describe(parent));
        });
    }

    private static Object removeActivity(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function function = activity(plugin, Json.integer(request, "activity", -1), model);
        Map<String, Object> removed = describe(function);

        session.markChanged();
        return inTransaction(session.getEngine(), () -> {
            DiagramBuilder builder = new DiagramBuilder(session, model, parentOf(function));
            builder.removeActivity(function);
            builder.commit();
            return Map.of("removed", removed);
        });
    }

    // ------------------------------------------------------------- plumbing

    private static Map<String, Object> describe(Function function) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", function.getElement().getId());
        out.put("name", function.getName());
        return out;
    }

    private static Function activity(DataPlugin plugin, long id, Qualifier model) {
        Function found = DiagramTools.findFunction(plugin, plugin.getBaseFunction(), id);
        if (found == null)
            throw new IllegalArgumentException("No activity with id " + id + " in model \""
                    + model.getName() + "\". Ids come from get_function_tree.");
        return found;
    }

    private static Function parentOf(Function function) {
        Object parent = function.getParent();
        if (!(parent instanceof Function))
            throw new IllegalArgumentException("\"" + function.getName() + "\" is the top of "
                    + "the model, so it is not on a diagram that can be changed.");
        return (Function) parent;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> end(Map<String, Object> request, String which) {
        Object value = request.get(which);
        if (!(value instanceof Map))
            throw new IllegalArgumentException("\"" + which + "\" must be an object: either "
                    + "{\"activity\": <id>, \"role\": \"output\"} or {\"border\": true}.");
        return (Map<String, Object>) value;
    }

    private static Function endActivity(DataPlugin plugin, Qualifier model,
                                        Map<String, Object> end) {
        Object id = end.get("activity");
        if (id == null)
            return null;
        return activity(plugin, Json.integer(end, "activity", -1), model);
    }

    /**
     * The side of the box an end attaches to, which is also the role the arrow plays there.
     *
     * <p>
     * An arrow leaves an output and arrives at an input, a control or a mechanism. That is
     * not a rule this adds - it is what the notation means - so a request the other way round
     * is a mistake worth naming rather than drawing.
     */
    private static int side(Map<String, Object> end, String which, Function activity,
                            boolean starting) {
        if (activity == null)
            return -1;
        boolean dfd = parentOf(activity).getDecompositionType() == MovingArea.DIAGRAM_TYPE_DFD;
        if (end.containsKey("side")) {
            if (!dfd)
                throw new IllegalArgumentException("side applies only to DFD arrows.");
            return switch (end.get("side").toString()) {
                case "left" -> DiagramBuilder.roleOf("input");
                case "right" -> DiagramBuilder.roleOf("output");
                case "top" -> DiagramBuilder.roleOf("control");
                case "bottom" -> DiagramBuilder.roleOf("mechanism");
                default -> throw new IllegalArgumentException("Use left, right, top, or bottom.");
            };
        }
        Object role = end.get("role");
        if (role == null)
            throw new IllegalArgumentException("\"" + which + "\" names an activity but no "
                    + "role. Say input, control, mechanism or output.");
        int wanted = DiagramBuilder.roleOf(role.toString());
        if (dfd)
            return wanted;
        boolean output = "output".equalsIgnoreCase(role.toString());
        if (starting && !output)
            throw new IllegalArgumentException("An arrow starts where something is produced, "
                    + "so \"from\" takes the role \"output\" - \"" + role + "\" is what the "
                    + "arrow is at the other end. Swap \"from\" and \"to\".");
        if (!starting && output)
            throw new IllegalArgumentException("An arrow ends where something is used, so "
                    + "\"to\" takes input, control or mechanism rather than \"output\". "
                    + "Swap \"from\" and \"to\".");
        return wanted;
    }

    private static Object linkDfdFlow(ModelSession session, Map<String, Object> request)
            throws Exception {
        Qualifier model = DiagramTools.resolveModel(session, request);
        DataPlugin plugin = session.getDataPlugin(model);
        Function child = activity(plugin, Json.integer(request, "activity", -1), model);
        Function parent = parentOf(child);
        if (parent.getDecompositionType() != MovingArea.DIAGRAM_TYPE_DFD
                || child.getDecompositionType() != MovingArea.DIAGRAM_TYPE_DFD)
            throw new IllegalArgumentException("The selected process must decompose one DFD sheet into another.");
        String name = Json.string(request, "name");
        boolean input = switch (Json.string(request, "direction")) {
            case "input" -> true;
            case "output" -> false;
            default -> throw new IllegalArgumentException("Choose direction input or output.");
        };

        List<Sector> parents = parent.getSectors().stream()
                .filter(s -> name.equals(s.getName()))
                .filter(s -> child.equals((input ? s.getEnd() : s.getStart()).getFunction()))
                .toList();
        List<Sector> children = child.getSectors().stream()
                .filter(s -> name.equals(s.getName()))
                .filter(s -> isDfdBoundary(input ? s.getStart() : s.getEnd()))
                .filter(s -> (input ? s.getEnd() : s.getStart()).getCrosspoint() != null)
                .toList();
        if (parents.size() != 1 || children.size() != 1)
            throw new IllegalArgumentException("Expected one parent and one child segment for " + name
                    + "; found " + parents.size() + " and " + children.size() + ".");
        Sector upper = parents.get(0);
        Sector lower = children.get(0);
        NSectorBorder parentEnd = input ? upper.getEnd() : upper.getStart();
        NSectorBorder childEnd = input ? lower.getStart() : lower.getEnd();
        if (parentEnd.getCrosspoint() == null)
            throw new IllegalArgumentException("The parent flow has no point on this process.");
        if (upper.getStream() == null || !upper.getStream().equals(lower.getStream()))
            throw new IllegalArgumentException("The selected segments must share one stream.");
        boolean alreadyLinked = childEnd.getCrosspoint() == parentEnd.getCrosspoint();
        if (!alreadyLinked) {
            session.markChanged();
            inTransaction(session.getEngine(), () -> {
                DiagramBuilder.attachDfdContinuation(lower, childEnd, parentEnd.getCrosspoint());
                return null;
            });
        }
        return Map.of("name", name, "activity", child.getElement().getId(),
                "direction", input ? "input" : "output", "already_linked", alreadyLinked);
    }

    private static boolean isDfdBoundary(NSectorBorder border) {
        Function function = border.getFunction();
        return border.getBorderType() >= 0 || function != null
                && (function.getType() == Function.TYPE_EXTERNAL_REFERENCE
                    || function.getType() == Function.TYPE_DATA_STORE);
    }

    private static Double endpointPosition(Map<String, Object> end) {
        Double position = number(end, "position");
        if (position != null && !(position >= 0 && position <= 1))
            throw new IllegalArgumentException("position must be between 0 and 1.");
        return position;
    }

    private static List<double[]> waypoints(Object value) {
        if (value == null)
            return null;
        if (!(value instanceof List<?> values))
            throw new IllegalArgumentException("via must be an array of [x, y] points.");
        var points = new ArrayList<double[]>();
        for (Object point : values) {
            if (!(point instanceof List<?> coordinates) || coordinates.size() != 2
                    || !(coordinates.get(0) instanceof Number x)
                    || !(coordinates.get(1) instanceof Number y)
                    || !(x.doubleValue() >= 7 && x.doubleValue() <= 793)
                    || !(y.doubleValue() >= 7 && y.doubleValue() <= 437))
                throw new IllegalArgumentException("Each via point must be inside the diagram as [x, y].");
            points.add(new double[]{x.doubleValue(), y.doubleValue()});
        }
        return points;
    }

    private static Double number(Map<String, Object> request, String key) {
        Object value = request.get(key);
        if (value == null)
            return null;
        if (value instanceof Number)
            return ((Number) value).doubleValue();
        try {
            return Double.valueOf(value.toString());
        } catch (NumberFormatException notANumber) {
            throw new IllegalArgumentException("\"" + key + "\" must be a number, not \""
                    + value + "\".");
        }
    }

    private interface Work {
        Object run() throws Exception;
    }

    /** One tool call, one Undo - the same discipline as every other change. */
    private static Object inTransaction(Engine engine, Work work) throws Exception {
        if (!(engine instanceof Journaled))
            return work.run();
        Journaled journal = (Journaled) engine;
        journal.startUserTransaction();
        boolean committed = false;
        try {
            Object result = work.run();
            journal.commitUserTransaction();
            committed = true;
            return result;
        } finally {
            if (!committed)
                try {
                    journal.rollbackUserTransaction();
                } catch (Exception e) {
                    System.err.println("Could not roll back after a failed change: " + e);
                }
        }
    }

    private DrawTools() {
    }
}
