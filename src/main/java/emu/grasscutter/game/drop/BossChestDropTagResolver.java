/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  emu.grasscutter.Grasscutter
 *  emu.grasscutter.data.DataLoader
 *  emu.grasscutter.data.GameData
 *  emu.grasscutter.data.common.ItemParamData
 *  emu.grasscutter.data.excels.InvestigationMonsterData
 *  emu.grasscutter.data.excels.RewardPreviewData
 */
package emu.grasscutter.game.drop;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.DataLoader;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.InvestigationMonsterData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public final class BossChestDropTagResolver {
    private static final Map<Integer, String> DROP_TAG_BY_GROUP = new HashMap<Integer, String>();
    private static final Map<Integer, String> DROP_TAG_BY_INVESTIGATION = new HashMap<Integer, String>();
    private static boolean loaded;

    private BossChestDropTagResolver() {
    }

    public static String resolve(int groupId, int monsterId) {
        if (groupId == 133706025) return "guardian_blade_of_drifting_snow";
        if (groupId == 139000001) return "wavebinder";
        BossChestDropTagResolver.ensureLoaded();
        String tag = DROP_TAG_BY_GROUP.get(groupId);
        if (tag != null) {
            return tag;
        }
        InvestigationMonsterData investigation = BossChestDropTagResolver.findInvestigation(groupId, monsterId);
        if (investigation != null && (tag = DROP_TAG_BY_INVESTIGATION.get(investigation.getId())) != null) {
            return tag;
        }
        return null;
    }

    public static String resolveChestTag(int groupId, String authoredTag) {
        return isPlaceholder(authoredTag) ? resolve(groupId, 0) : authoredTag;
    }

    private static boolean isPlaceholder(String tag) {
        return tag == null || tag.isBlank() || "采集动物".equals(tag) || "魔法生物".equals(tag);
    }

    public static int resolveBossMaterialId(int monsterId) {
        InvestigationMonsterData investigation = BossChestDropTagResolver.findInvestigation(0, monsterId);
        if (investigation == null) {
            return 0;
        }
        RewardPreviewData preview = BossChestDropTagResolver.resolveRewardPreview(investigation.getRewardPreviewId());
        if (preview == null || preview.getPreviewItems() == null) {
            return 0;
        }
        for (ItemParamData param : preview.getPreviewItems()) {
            if (param.getId() <= 100000) continue;
            return param.getId();
        }
        return 0;
    }

    private static RewardPreviewData resolveRewardPreview(int previewId) {
        RewardPreviewData preview = (RewardPreviewData)GameData.getRewardPreviewDataMap().get(previewId);
        if (preview != null) {
            return preview;
        }
        for (int offset = 1; offset <= 4; ++offset) {
            preview = (RewardPreviewData)GameData.getRewardPreviewDataMap().get(previewId - offset);
            if (preview == null) continue;
            return preview;
        }
        return null;
    }

    private static InvestigationMonsterData findInvestigation(int groupId, int monsterId) {
        for (InvestigationMonsterData investigation : GameData.getInvestigationMonsterDataMap().values()) {
            if (monsterId > 0 && investigation.getMonsterIdList() != null && investigation.getMonsterIdList().contains(monsterId)) {
                return investigation;
            }
            if (groupId <= 0 || investigation.getGroupIdList() == null || !investigation.getGroupIdList().contains(groupId)) continue;
            return investigation;
        }
        return null;
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        // Fill gaps in old installations while preserving configured reward overrides.
        try (var reader = DataLoader.loadReader("boss-drop-tags.json")) {
            mergeTags(JsonUtils.loadToClass(reader, TagConfig.class), false);
        } catch (IOException e) {
            Grasscutter.getLogger().warn("Could not load local boss-drop-tags.json", e);
        }
        try (var reader = Files.newBufferedReader(FileUtils.getBundledDataPath("boss-drop-tags.json"))) {
            mergeTags(JsonUtils.loadToClass(reader, TagConfig.class), true);
        } catch (IOException e) {
            Grasscutter.getLogger().warn("Could not load bundled boss-drop-tags.json", e);
        }
    }

    private static void mergeTags(TagConfig config, boolean bundled) {
        if (config == null) return;
        mergeTags(config.byGroupId, DROP_TAG_BY_GROUP, bundled);
        mergeTags(config.byInvestigationId, DROP_TAG_BY_INVESTIGATION, bundled);
    }

    private static void mergeTags(
            Map<String, String> source, Map<Integer, String> target, boolean bundled) {
        if (source == null) return;
        source.forEach((key, tag) -> {
            int id = Integer.parseInt(key);
            if (bundled) {
                target.compute(id, (ignored, previous) -> isPlaceholder(previous) ? tag : previous);
            } else {
                target.put(id, tag);
            }
        });
    }

    private static final class TagConfig {
        private Map<String, String> byGroupId;
        private Map<String, String> byInvestigationId;

        private TagConfig() {
        }

        public Map<String, String> getByGroupId() {
            return this.byGroupId;
        }

        public Map<String, String> getByInvestigationId() {
            return this.byInvestigationId;
        }
    }
}

