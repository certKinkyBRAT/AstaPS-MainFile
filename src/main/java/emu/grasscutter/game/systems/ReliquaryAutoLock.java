package emu.grasscutter.game.systems;

import static emu.grasscutter.game.props.PlayerProperty.PROP_IS_AUTO_UNLOCK_SPECIFIC_EQUIP;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.inventory.EquipType;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ReliquaryAutoLock {
    private static final int CRIT_RATE_CIRCLET_OPTION = 2;

    private ReliquaryAutoLock() {}

    static boolean isEnabled(Player player) {
        return player.getProperties().getOrDefault(PROP_IS_AUTO_UNLOCK_SPECIFIC_EQUIP.getId(), 0) == 1;
    }

    public static void applyOnGain(Player player, GameItem item) {
        if (!item.isLocked() && item.getItemData().getRankLevel() == 5 && isEnabled(player)
                && matches(item, player.getReliquaryState(), ReliquaryConfig.get())) {
            item.setLocked(true);
        }
    }

    static boolean matches(GameItem item, ReliquaryState state, ReliquaryConfig config) {
        var data = item.getItemData();
        var slot = data.getEquipType();
        if (slot == null) return false;

        int mainProp = mainProperty(item);
        if (excludesCritRateCirclet(item, mainProp, state)) return false;

        Set<Integer> substats = new HashSet<>();
        for (int id : item.getAppendPropIdList()) {
            var affix = GameData.getReliquaryAffixDataMap().get(id);
            if (affix != null && affix.getFightProp() != null) substats.add(affix.getFightProp().getId());
        }

        boolean allowThreeLineRolls = false;
        boolean disableRecommended = false;
        for (int id : state.enabledOptions) {
            var option = config.options.get(id);
            if (option == null) continue;
            switch (option.type()) {
                case "GENERAL_LOCK" -> {
                    if (option.slot() == slot && option.props().contains(mainProp)) return true;
                }
                case "ANY_EQUIP_TYPE_ADD_PROP_GENERAL_LOCK" -> {
                    if (!option.props().isEmpty() && substats.containsAll(option.props())) return true;
                }
                case "APPEND_FIGHT_PROP_PRECISE_LOCK" -> allowThreeLineRolls = true;
                case "DEFAULT_SCHEME_DISABLE_SWITCH" -> disableRecommended = true;
                default -> { }
            }
        }

        int set = data.getSetId();
        boolean relaxOptional = allowThreeLineRolls && substats.size() == 3;
        return matchesPlan(state.schemes.getOrDefault(set, List.of()), slot, mainProp, substats, relaxOptional)
                || (!disableRecommended && !state.disabledSets.contains(set)
                        && matchesPlan(config.defaults.getOrDefault(set, List.of()), slot, mainProp,
                                substats, relaxOptional));
    }

    static boolean excludesCritRateCirclet(GameItem item, int mainProp, ReliquaryState state) {
        return item.getItemData().getEquipType() == EquipType.EQUIP_DRESS
                && mainProp == FightProperty.FIGHT_PROP_CRITICAL.getId()
                && !state.enabledOptions.contains(CRIT_RATE_CIRCLET_OPTION);
    }

    static int mainProperty(GameItem item) {
        var main = GameData.getReliquaryMainPropDataMap().get(item.getMainPropId());
        return main == null || main.getFightProp() == null ? 0 : main.getFightProp().getId();
    }

    private static boolean matchesPlan(List<ReliquaryState.LockScheme> plans, EquipType slot,
            int mainProp, Set<Integer> substats, boolean relaxOptional) {
        for (var plan : plans) {
            var main = plan.main.stream().filter(filter -> filter.equipType == slot.getValue())
                    .findFirst().orElse(null);
            var append = plan.append.stream().filter(filter -> filter.equipType == slot.getValue())
                    .findFirst().orElse(null);
            if (main == null && append == null) continue;
            if (main != null && !main.props.isEmpty() && !main.props.contains(mainProp)) continue;
            if (append != null) {
                if (!substats.containsAll(append.required)) continue;
                int minimum = relaxOptional && append.minCount > 1 ? append.minCount - 1 : append.minCount;
                if (append.optional.stream().filter(substats::contains).count() < minimum) continue;
            }
            if ((main != null && !main.props.isEmpty())
                    || (append != null && (!append.required.isEmpty() || append.minCount > 0))) return true;
        }
        return false;
    }
}
