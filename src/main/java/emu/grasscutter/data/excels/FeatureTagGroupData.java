package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

@ResourceType(name = "FeatureTagGroupExcelConfigData.json")
public final class FeatureTagGroupData extends GameResource {
    @SerializedName(value = "groupID", alternate = {"groupId"})
    @Getter
    private int id;

    @SerializedName(value = "tagIDs", alternate = {"tagIds"})
    @Getter
    private int[] tagIds;
}
