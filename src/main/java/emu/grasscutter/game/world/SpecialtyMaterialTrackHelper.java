package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.GameDepot;
import emu.grasscutter.game.entity.gadget.GatherInteractHelper;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.game.managers.mapmark.MapMark;
import emu.grasscutter.game.managers.mapmark.MapMarksManager;
import emu.grasscutter.game.managers.mapmark.MapMarksManager.SpecialtyTracking;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.TrackGatherMaterialRspOuterClass.TrackGatherMaterialRsp;
import emu.grasscutter.net.proto.MapMarkFromTypeOuterClass.MapMarkFromType;
import emu.grasscutter.net.proto.MapMarkPointTypeOuterClass.MapMarkPointType;
import emu.grasscutter.server.packet.send.PacketMarkMapRsp;
import emu.grasscutter.server.packet.send.PacketOneoffGatherPointDetectorDataNotify;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Adds collection markers from authored overworld spawns and supplemental server data. */
public final class SpecialtyMaterialTrackHelper {
    private static final int ROMARITIME_FLOWER = 101233;
    private static final String MATERIALS_FILE = "specialty_materials_points.json";
    private static final Pattern SCRIPT_SPAWN = Pattern.compile(
            "^\\s*\\{\\s*config_id\\s*=\\s*(\\d+),\\s*(gadget|monster)_id\\s*=\\s*(\\d+),\\s*"
                    + "pos\\s*=\\s*\\{\\s*x\\s*=\\s*([+-]?[\\d.eE+-]+),\\s*"
                    + "y\\s*=\\s*([+-]?[\\d.eE+-]+),\\s*z\\s*=\\s*([+-]?[\\d.eE+-]+)\\s*}");
    private static final Pattern POINT_TYPE = Pattern.compile("\\bpoint_type\\s*=\\s*(\\d+)");

    private static final class BackgroundIndex {
        private static final CompletableFuture<Void> READY =
                CompletableFuture.runAsync(SpecialtyMaterialTrackHelper::ensureLoaded);
    }

    record AuthoredPoint(int configId, int entityId, boolean monster, int pointType, Position position) {
        int itemId() {
            return monster ? OpenWorldSpawnHelper.specialtyAnimalItemId(entityId)
                    : GatherInteractHelper.resolveGatherItemId(pointType, entityId);
        }
    }

    static AuthoredPoint parseAuthoredPoint(String line) {
        var match = SCRIPT_SPAWN.matcher(line);
        if (!match.find()) return null;
        var point = POINT_TYPE.matcher(line);
        return new AuthoredPoint(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(3)),
                "monster".equals(match.group(2)), point.find() ? Integer.parseInt(point.group(1)) : 0,
                new Position(Float.parseFloat(match.group(4)), Float.parseFloat(match.group(5)),
                        Float.parseFloat(match.group(6))));
    }

    private record PointLocation(int scene, int x, int y, int z) {}

    private static final String MARK_PREFIX = "Specialty:";
    private static final String LEGACY_PREFIX = "mat:";
    private static volatile Map<Integer, List<CollectionPoint>> byItemId;

    record CollectionPoint(int sceneId, int groupId, int configId, Position position) {
        PointLocation location() {
            return new PointLocation(sceneId, Math.round(position.getX()),
                    Math.round(position.getY()), Math.round(position.getZ()));
        }

        boolean isAvailable(Player player) {
            Scene scene = player.getWorld() == null ? null : player.getWorld().getScenes().get(sceneId);
            return !OpenWorldSpawnHelper.isEntityRespawnBlocked(scene, groupId, configId);
        }
    }

    private SpecialtyMaterialTrackHelper() {}

    public static void warmUp() {
        BackgroundIndex.READY.exceptionally(error -> {
            Grasscutter.getLogger().warn("Could not index collection points", error);
            return null;
        });
    }

    public static void trackFromInventory(Player player, int itemId, String source) {
        var request = new SpecialtyTracking(itemId, source, player.getWorld());
        player.getMapMarksManager().setSpecialtyTracking(request);
        BackgroundIndex.READY.thenRun(() -> queueCollectionRefresh(player, request));
    }

    static void onCollected(Scene scene, int groupId, int configId, int itemId) {
        var index = byItemId;
        var world = scene.getWorld();
        if (index == null || world == null || itemId <= 0) return;
        boolean mapped = index.getOrDefault(itemId, List.of()).stream()
                .anyMatch(point -> point.sceneId() == scene.getId() && point.groupId() == groupId
                        && point.configId() == configId);
        if (!mapped) return;

        for (var player : List.copyOf(world.getPlayers())) {
            var tracking = player.getMapMarksManager().getSpecialtyTracking();
            if (tracking != null && tracking.itemId() == itemId && tracking.world() == world) {
                queueCollectionRefresh(player, tracking);
            }
        }
    }

    private static void queueCollectionRefresh(Player player, SpecialtyTracking request) {
        var server = player.getServer();
        if (server == null) return;
        server.getScheduler().scheduleTask(() -> {
            if (player.getMapMarksManager().getSpecialtyTracking() == request
                    && player.getWorld() == request.world() && player.getSession().isActive()) {
                sendCollectionCircles(player, request);
            }
        });
    }

    private static void sendCollectionCircles(Player player, SpecialtyTracking request) {
        var response = collectionResponse(request.itemId(), request.source(),
                byItemId.getOrDefault(request.itemId(), List.of()), point -> point.isAvailable(player));
        var packet = new BasePacket(PacketOpcodes.TrackGatherMaterialRsp);
        packet.setData(response);
        player.sendPacket(packet);
        Grasscutter.getLogger().debug("Go Collect material {} returned {} collection circles",
                request.itemId(), response.getCirclesCount());
    }

    static TrackGatherMaterialRsp collectionResponse(int itemId, String source,
            List<CollectionPoint> points, Predicate<CollectionPoint> isAvailable) {
        var response = TrackGatherMaterialRsp.newBuilder().setMaterialId(itemId).setSource(source);
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            if (isAvailable.test(point)) {
                response.addCircles(collectionCircle(i + 1, point.sceneId(), point.position()));
            }
        }
        return response.build();
    }

    static boolean includeSupplementalPoint(int itemId) {
        // The old Fontaine overlay duplicates authored Romaritime spawns and includes approximate locations.
        return itemId != ROMARITIME_FLOWER;
    }

    static TrackGatherMaterialRsp.Circle collectionCircle(int id, int sceneId, Position position) {
        return TrackGatherMaterialRsp.Circle.newBuilder()
                .setCircleId(id)
                .setSceneId(sceneId)
                .setRadius(35)
                .setCenter(TrackGatherMaterialRsp.Circle.Center.newBuilder()
                        .setX(position.getX())
                        .setZ(position.getZ()))
                .build();
    }

    private static void indexAuthoredPoints(Map<Integer, List<CollectionPoint>> points) {
        for (var scene : GameData.getSceneDataMap().values()) {
            if (scene.getSceneType() != SceneType.SCENE_WORLD || scene.getId() >= 2000) continue;
            int sceneId = scene.getId();
            Path root = FileUtils.getScriptPath("Scene/" + sceneId);
            if (!Files.isDirectory(root)) continue;
            String prefix = "scene" + sceneId + "_group";
            var filename = Pattern.compile(prefix + "(\\d+)\\.lua");
            try (var paths = Files.newDirectoryStream(root, prefix + "*.lua")) {
                for (Path script : paths) {
                    var name = filename.matcher(script.getFileName().toString());
                    if (!name.matches()) continue;
                    int groupId = Integer.parseInt(name.group(1));
                    try (var lines = Files.newBufferedReader(script, StandardCharsets.UTF_8)) {
                        for (String line; (line = lines.readLine()) != null; ) {
                            var point = parseAuthoredPoint(line);
                            if (point == null) continue;
                            int itemId = point.itemId();
                            if (!OpenWorldSpawnHelper.isLocalSpecialty(itemId)) continue;
                            points.computeIfAbsent(itemId, ignored -> new ArrayList<>()).add(
                                    new CollectionPoint(sceneId, groupId, point.configId(), point.position()));
                        }
                    } catch (IOException e) {
                        Grasscutter.getLogger().debug("Could not read collection points in {}", script, e);
                    }
                }
            } catch (IOException e) {
                Grasscutter.getLogger().warn("Could not list collection scripts in {}", root, e);
            }
        }
    }

    private static void ensureLoaded() {
        if (byItemId != null) return;
        synchronized (SpecialtyMaterialTrackHelper.class) {
            if (byItemId != null) return;
            Map<Integer, List<CollectionPoint>> map = new HashMap<>();
            indexAuthoredPoints(map);
            Path supplemental = FileUtils.getDataPath(MATERIALS_FILE);
            Map<Integer, List<CollectionPoint>> custom = new HashMap<>();
            try {
                if (Files.isRegularFile(supplemental)) {
                    String raw = Files.readString(supplemental, StandardCharsets.UTF_8);
                    JsonArray arr = JsonParser.parseString(raw).getAsJsonArray();
                    for (int i = 0; i < arr.size(); i++) {
                        JsonObject o = arr.get(i).getAsJsonObject();
                        if (!o.has("itemId")) continue;
                        int itemId = o.get("itemId").getAsInt();
                        if (!includeSupplementalPoint(itemId)) continue;
                        float x = o.get("x").getAsFloat();
                        float y = o.has("y") ? o.get("y").getAsFloat() : 0f;
                        float z = o.get("z").getAsFloat();
                        int id = o.get("id").getAsInt();
                        custom.computeIfAbsent(itemId, k -> new ArrayList<>()).add(
                                new CollectionPoint(3, NodKraiExploreSpawnHelper.specialtyGroupId(id),
                                        id, new Position(x, y, z)));
                    }
                }
            } catch (Throwable t) {
                Grasscutter.getLogger().warn("SpecialtyMaterialTrackHelper load fail: {}", t.toString());
            }
            for (var entries : GameDepot.getSpawnLists().values()) {
                for (var entry : entries) {
                    if (entry.getGroup() == null || entry.getPos() == null) continue;
                    int itemId = entry.getGatherItemId() > 0 ? entry.getGatherItemId()
                            : GatherInteractHelper.resolveGatherItemId(0, entry.getGadgetId());
                    if (itemId == 0) itemId = OpenWorldSpawnHelper.specialtyAnimalItemId(entry.getMonsterId());
                    if (!OpenWorldSpawnHelper.isLocalSpecialty(itemId) || !includeSupplementalPoint(itemId)) continue;
                    var group = entry.getGroup();
                    map.computeIfAbsent(itemId, ignored -> new ArrayList<>()).add(
                            new CollectionPoint(group.getSceneId(), group.getGroupId(),
                                    entry.getConfigId(), entry.getPos()));
                }
            }
            custom.forEach((item, points) -> map.computeIfAbsent(item, ignored -> new ArrayList<>()).addAll(points));
            map.replaceAll((ignored, points) -> {
                var unique = new LinkedHashMap<PointLocation, CollectionPoint>();
                points.forEach(point -> unique.putIfAbsent(point.location(), point));
                return unique.values().stream()
                        .sorted(Comparator.comparingInt(CollectionPoint::sceneId)
                                .thenComparingInt(CollectionPoint::groupId)
                                .thenComparingInt(CollectionPoint::configId))
                        .toList();
            });
            byItemId = Map.copyOf(map);
            Grasscutter.getLogger()
                    .info(
                            "SpecialtyMaterialTrackHelper loaded {} item types, {} points",
                            map.size(),
                            map.values().stream().mapToInt(List::size).sum());
        }
    }

    private static String displayName(int itemId) {
        switch (itemId) {
            case 101253:
                return "Purpurbloom";
            case 101255:
                return "Dracolite";
            case 101254:
                return "Skysplit Gem";
            case ROMARITIME_FLOWER:
                return "Romaritime Flower";
            case 101235:
                return "Lumidouce Bell";
            case 101268:
                return "Icegrass";
            case 101269:
                return "Pine Amber";
            case 101231:
                return "Clearwater Grass";
            case 101232:
                return "Pale Crystal Shell";
            default:
                return "Material " + itemId;
        }
    }

    private static boolean isSpecialtyMark(String name) {
        return name != null
                && (name.startsWith(MARK_PREFIX)
                        || name.startsWith(LEGACY_PREFIX)
                        || name.startsWith("Purpurbloom")
                        || name.startsWith("Dracolite")
                        || name.startsWith("Lumidouce")
                        || name.startsWith("Icegrass")
                        || name.startsWith("Pine")
                        || name.startsWith("Skysplit")
                        || name.startsWith("Clearwater")
                        || name.startsWith("Pale")
                        || name.startsWith("Material") && name.matches("Material \\d+#\\d+")
                        // Legacy marks created before the rename still carry the old Chinese names.
                        // Kept as escapes so /trackmat clear can still remove them.
                        || name.startsWith("\u67af\u53f6")
                        || name.startsWith("\u7409\u9cde")
                        || name.startsWith("\u67d4\u706f")
                        || name.startsWith("\u51ac\u65e5")
                        || name.startsWith("\u677e\u8102")
                        || name.startsWith("\u88c2\u7a7a")
                        || name.startsWith("\u8309\u6d01")
                        || name.startsWith("\u82cd\u6676")
                        || name.startsWith("\u6750\u6599"));
    }

    public static int resolveItemId(String token) {
        if (token == null || token.isBlank()) return 0;
        token = token.trim();
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException ignored) {
        }
        String t = token.toLowerCase(Locale.ROOT);
        Map<String, Integer> aliases = new HashMap<>();
        aliases.put("purpurbloom", 101253);
        aliases.put("withering", 101253);
        aliases.put("dracolite", 101255);
        aliases.put("skysplit", 101254);
        aliases.put("lumidouce", 101235);
        aliases.put("romaritime flower", 101233);
        aliases.put("icelea", 101268);
        aliases.put("pineamber", 101269);
        aliases.put("pine", 101269);
        Integer id = aliases.get(t);
        if (id != null) return id;
        for (Map.Entry<String, Integer> e : aliases.entrySet()) {
            if (e.getKey().contains(t) || t.contains(e.getKey())) return e.getValue();
        }
        return 0;
    }

    public static int track(Player player, int itemId) {
        if (player == null || itemId <= 0) return 0;
        ensureLoaded();
        List<CollectionPoint> points = byItemId.getOrDefault(itemId, List.of()).stream()
                .filter(point -> point.isAvailable(player))
                .sorted(Comparator.comparingDouble(point -> point.sceneId() == player.getSceneId()
                        ? point.position().computeDistance(player.getPosition()) : Double.MAX_VALUE))
                .toList();
        if (points.isEmpty()) return 0;

        MapMarksManager mgr = player.getMapMarksManager();
        synchronized (mgr) {
            return replaceMarkers(player, itemId, points, mgr);
        }
    }

    private static int replaceMarkers(
            Player player, int itemId, List<CollectionPoint> points, MapMarksManager mgr) {
        Map<String, MapMark> marks = mgr.getMapMarks();

        Iterator<Map.Entry<String, MapMark>> it = marks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, MapMark> e = it.next();
            if (e.getValue() != null && isSpecialtyMark(e.getValue().getName())) {
                it.remove();
            }
        }

        String baseName = displayName(itemId);
        int added = 0;
        var hints = new LinkedHashSet<Position>();
        for (var point : points) {
            if (marks.size() >= MapMarksManager.mapMarkMaxCount) break;
            String name = MARK_PREFIX + " " + baseName + " #" + (added + 1);
            MapMark mark =
                    new MapMark(
                            point.sceneId(),
                            name,
                            point.position(),
                            MapMarkPointType.MapMarkPointType_COLLECTION,
                            MapMarkFromType.MapMarkFromType_NOE,
                            0,
                            0);
            if (mgr.addMapMark(mark)) {
                added++;
                if (point.sceneId() == 3) hints.add(point.position());
            }
        }

        try {
            mgr.save();
        } catch (Throwable ignored) {
        }
        player.getSession().send(new PacketMarkMapRsp(marks));
        // Detector notify carries materialId - client may show material-icon style hints.
        try {
            player.getSession().send(new PacketOneoffGatherPointDetectorDataNotify(itemId, List.copyOf(hints)));
        } catch (Throwable t) {
            Grasscutter.getLogger().debug("detector notify failed: {}", t.toString());
        }
        Grasscutter.getLogger()
                .info(
                        "SpecialtyMaterialTrackHelper uid={} itemId={} name={} marked={}",
                        player.getUid(),
                        itemId,
                        baseName,
                        added);
        return added;
    }

    public static int clear(Player player) {
        if (player == null) return 0;
        MapMarksManager manager = player.getMapMarksManager();
        manager.setSpecialtyTracking(null);
        synchronized (manager) {
            return clearMarkers(player, manager);
        }
    }

    private static int clearMarkers(Player player, MapMarksManager mgr) {
        Map<String, MapMark> marks = mgr.getMapMarks();
        int removed = 0;
        Iterator<Map.Entry<String, MapMark>> it = marks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, MapMark> e = it.next();
            if (e.getValue() != null && isSpecialtyMark(e.getValue().getName())) {
                it.remove();
                removed++;
            }
        }
        try {
            mgr.save();
        } catch (Throwable ignored) {
        }
        player.getSession().send(new PacketMarkMapRsp(marks));
        try {
            player.getSession().send(new PacketOneoffGatherPointDetectorDataNotify(0, List.of()));
        } catch (Throwable ignored) {
        }
        return removed;
    }
}
