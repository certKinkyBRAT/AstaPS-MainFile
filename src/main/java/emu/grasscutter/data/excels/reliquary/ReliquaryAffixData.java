package emu.grasscutter.data.excels.reliquary;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import emu.grasscutter.game.props.FightProperty;
import lombok.Getter;

@ResourceType(name = "ReliquaryAffixExcelConfigData.json")
@Getter
public class ReliquaryAffixData extends GameResource {
    @Getter
    private int id;

    private int depotId;
    private int groupId;

    @SerializedName("propType")
    private FightProperty fightProp;

    private float propValue;
    private int weight;
    private int upgradeWeight;

    public float getCombatValue() {
        if (fightProp == FightProperty.FIGHT_PROP_CRITICAL
                || fightProp == FightProperty.FIGHT_PROP_CRITICAL_HURT) {
            int tiers = GameDepot.getRelicAffixValueTierCount(this);
            if (tiers > 0 && GameDepot.getRelicAffixValueTier(this) == tiers - 1) {
                return propValue * 1.10f;
            }
        }
        return propValue;
    }

    @Override
    public void onLoad() {
        if (this.weight <= 0) {
            this.weight = RelicWeightDefaults.affix(this.fightProp);
        }
        if (this.upgradeWeight <= 0) {
            this.upgradeWeight = RelicWeightDefaults.UPGRADE_WEIGHT;
        }
    }
}
