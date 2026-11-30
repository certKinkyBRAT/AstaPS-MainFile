package emu.grasscutter.game.ability;

import emu.grasscutter.game.entity.GameEntity;

/** Keeps the weapon's client-side reaction and healing stack counters from being replayed. */
public final class HymnOfTheMaelstrom {
    private static final String ABILITY = "Weapon_Catalyst_Bludnye";
    private static final String REACTION_MARK = "UNIQUE_Weapon_Bludnye_ReactionMark";

    private HymnOfTheMaelstrom() {}

    public static boolean isClientOwnedGlobal(Ability ability, String key) {
        return isHymn(ability) && key != null && switch (key) {
            case "_ABILITY_Weapon_Bludnye_ReactionMark",
                    "_ABILITY_Weapon_Bludnye_BuffCount",
                    "_ABILITY_Weapon_Bludnye_MaxHP" -> true;
            default -> false;
        };
    }

    public static boolean isClientOwnedReactionMark(Ability ability, String modifierName) {
        return isHymn(ability) && REACTION_MARK.equals(modifierName);
    }

    private static boolean isHymn(Ability ability) {
        return ability != null && ability.getData() != null && isAbilityName(ability.getData().abilityName);
    }

    static boolean isAbilityName(String name) {
        return ABILITY.equals(name);
    }

    static Ability findInstance(GameEntity entity) {
        if (entity != null) {
            for (var ability : entity.getInstancedAbilities()) {
                if (isHymn(ability)) return ability;
            }
        }
        return null;
    }
}
