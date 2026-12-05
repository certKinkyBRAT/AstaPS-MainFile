package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.TrackGatherMaterialRspOuterClass.TrackGatherMaterialRsp;
import emu.grasscutter.net.proto.TrackGatherMaterialReqOuterClass.TrackGatherMaterialReq;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpecialtyCollectionTest {
    @Test
    void parsesTheCapturedGoCollectRequest() throws Exception {
        var request = TrackGatherMaterialReq.parseFrom(
                HexFormat.of().parseHex("50f19606620e436865636b466f7263654261636b"));
        assertEquals(9469, PacketOpcodes.TrackGatherMaterialReq);
        assertEquals(101233, request.getMaterialId());
        assertEquals("CheckForceBack", request.getSource());
    }

    @Test
    void encodesTheNativeCollectionCircleInMapCoordinates() throws Exception {
        var response = TrackGatherMaterialRsp.newBuilder()
                .setMaterialId(101233)
                .setSource("CheckForceBack")
                .addCircles(SpecialtyMaterialTrackHelper.collectionCircle(
                        1, 3, new Position(2353.217f, 485.499f, 4687.916f)))
                .build();
        var fields = UnknownFieldSet.parseFrom(response.toByteArray());
        assertEquals(7240, PacketOpcodes.TrackGatherMaterialRsp);
        assertEquals(101233L, fields.getField(10).getVarintList().getFirst());
        assertEquals("CheckForceBack", fields.getField(12).getLengthDelimitedList().getFirst().toStringUtf8());
        var circle = UnknownFieldSet.parseFrom(fields.getField(5).getLengthDelimitedList().getFirst());
        assertEquals(3L, circle.getField(15).getVarintList().getFirst());
        var center = UnknownFieldSet.parseFrom(circle.getField(9).getLengthDelimitedList().getFirst());
        assertEquals(2353.217f, Float.intBitsToFloat(center.getField(1).getFixed32List().getFirst()));
        assertEquals(4687.916f, Float.intBitsToFloat(center.getField(2).getFixed32List().getFirst()));
    }

    @Test
    void gatheringDropsOnlyTheConsumedCircleAndKeepsTheOtherIdsStable() {
        var first = new SpecialtyMaterialTrackHelper.CollectionPoint(3, 133403599, 599002,
                new Position(2363, 456, 4559));
        var second = new SpecialtyMaterialTrackHelper.CollectionPoint(3, 133403599, 599004,
                new Position(2370, 460, 4559));
        var points = List.of(first, second);
        var before = SpecialtyMaterialTrackHelper.collectionResponse(101233, "CheckForceBack", points, p -> true);
        var after = SpecialtyMaterialTrackHelper.collectionResponse(
                101233, "CheckForceBack", points, point -> point.configId() != first.configId());
        var depleted = SpecialtyMaterialTrackHelper.collectionResponse(
                101233, "CheckForceBack", points, p -> false);

        assertEquals(2, before.getCirclesCount());
        assertEquals(List.of(before.getCircles(1)), after.getCirclesList());
        assertEquals(0, depleted.getCirclesCount());
        assertEquals(before.getMaterialId(), depleted.getMaterialId());
        assertEquals(before.getSource(), depleted.getSource());
    }

    @Test
    void onlyRomaritimeUsesAuthoredLocationsInPlaceOfTheSupplementalOverlay() {
        assertFalse(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101233));
        assertTrue(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101232));
        assertTrue(SpecialtyMaterialTrackHelper.includeSupplementalPoint(101239));
    }

    @Test
    void loadsTheSpecialtyTableWithTheServerGsonVersion(@TempDir Path directory) throws Exception {
        var table = Files.writeString(directory.resolve("MaterialSourceData.json"), """
                [
                  {"id":101233,"jumpTargets":["JUMP_TRACKING_GATHER_CIRCLE"]},
                  {"id":100001,"jumpTargets":["JUMP_TRACKING_MONSTER"]},
                  {"id":100002}
                ]
                """);
        assertEquals(Set.of(101233), OpenWorldSpawnHelper.loadSpecialtyItemIds(table));
    }

    @Test
    void indexesAuthoredPlantsWithAndWithoutPointTypes() {
        String romaritime = """
                { config_id = 598006, gadget_id = 70540055, pos = { x = 2353.217, y = 485.499, z = 4687.916 }, rot = { x = 0, y = 299.261, z = 0 }, level = 1, route_id = 0, state = 0 },
                """;
        var point = SpecialtyMaterialTrackHelper.parseAuthoredPoint(romaritime);
        assertNotNull(point);
        assertEquals(598006, point.configId());
        assertEquals(70540055, point.entityId());
        assertEquals(0, point.pointType());
        assertFalse(point.monster());
        assertTrue(SpecialtyMaterialTrackHelper.parseAuthoredPoint(
                romaritime.replace("gadget_id = 70540055", "monster_id = 28050401")).monster());
        assertEquals(2353.217f, point.position().getX());
        assertEquals(2063, SpecialtyMaterialTrackHelper.parseAuthoredPoint(
                romaritime.replace("state = 0", "point_type = 2063")).pointType());
    }
}
