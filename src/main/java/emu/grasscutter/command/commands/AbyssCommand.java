package emu.grasscutter.command.commands;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.command.Command;
import emu.grasscutter.command.CommandHandler;
import emu.grasscutter.command.CommandOutput;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.tower.TowerSystem;
import picocli.CommandLine;

@Command(label = "abyss", targetRequirement = Command.TargetRequirement.NONE)
public final class AbyssCommand implements CommandHandler {
    @Override
    public CommandLine createCommandLine(Player sender, Player targetPlayer) {
        return new CommandLine(new Args(sender));
    }

    @CommandLine.Command(name = "abyss", description = "Show the time until the Spiral Abyss resets.")
    private record Args(Player sender) implements Runnable {
        @Override
        public void run() {
            if (!TowerSystem.hasResetDeadline()) {
                CommandOutput.sendMessage(sender, "Spiral Abyss resets after you earn 36 stars on Floors 9–12.");
                return;
            }
            var tower = Grasscutter.getGameServer().getTowerSystem();
            long remaining = Math.max(0, tower.getNextScheduleChangeTime().getTime() - System.currentTimeMillis());
            long seconds = (remaining + 999) / 1000;
            String countdown = "Spiral Abyss resets in %d:%02d:%02d."
                    .formatted(seconds / 3600, (seconds / 60) % 60, seconds % 60);
            if (TowerSystem.isCompletionResetEnabled()) {
                countdown += " You can also reset your own rotation by earning 36 stars on Floors 9–12.";
            }
            CommandOutput.sendMessage(sender, countdown);
        }
    }
}
