package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.dungeons.fallback.MissingDomainFallbackManager;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.tower.TowerAbyssFix;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSelectWorktopOptionRsp;

@Opcodes(PacketOpcodes.SelectWorktopOptionReq)
public class HandlerSelectWorktopOptionReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SelectWorktopOptionReq req = SelectWorktopOptionReq.parseFrom(payload);

        var retcode = Retcode.RET_FAIL;
        try {
            var player = session.getPlayer();
            var scene = player.getScene();
            var entity = scene == null ? null : scene.getEntityById(req.getGadgetEntityId());

            if (player.getTowerManager().isMidHalfTransitionPending()) return;
            if (!(entity instanceof EntityGadget gadget)) {
                retcode = Retcode.RET_GADGET_NOT_EXIST;
                return;
            }

            if (gadget.getContent() instanceof emu.grasscutter.game.entity.gadget.GadgetLiyueJadeMaterials jade) {
                retcode = jade.openCage(player, req.getOptionId())
                        ? Retcode.RET_SUCC : Retcode.RET_WORKTOP_OPTION_NOT_EXIST;
                return;
            }
            if (!(gadget.getContent() instanceof GadgetWorktop worktop)
                    || !worktop.getWorktopOptions().contains(req.getOptionId())) {
                retcode = Retcode.RET_WORKTOP_OPTION_NOT_EXIST;
                return;
            }

            var dungeon = scene.getDungeonManager();
            if (req.getOptionId() == TowerAbyssFix.NEXT_FLOOR_OPTION && TowerAbyssFix.isTowerKey(gadget)
                    && dungeon != null && dungeon.isTowerDungeon() && dungeon.isEnded()
                    && player.getTowerManager().getCurrentLevel() == 4 && player.getTowerManager().hasNextFloor()) {
                retcode = player.getTowerManager().enterLevel(scene.getPrevScenePoint(), false)
                        ? Retcode.RET_SUCC : Retcode.RET_FAIL;
                return;
            }

            // Andrius first: avoid lua suite-3 CreateMonster stacking a second boss.
            if (emu.grasscutter.game.world.AndriusTrialStartHelper.tryStart(
                    player, gadget, req.getOptionId())) {
                retcode = Retcode.RET_SUCC;
                return;
            }

            // Ley-line encounters dispatch their original EVENT_SELECT_OPTION once.
            // Do not also deliver the legacy EVENT_SELECT_OPTION trigger.
            boolean notifyLua = !(scene.getBlossomManager() != null
                    && scene.getBlossomManager().isAuthoredWorktop(
                            gadget.getGroupId(), gadget.getGadgetId())
                    && req.getOptionId() == 187);
            scene.selectWorktopOptionWith(req);
            if (notifyLua) {
                var args = new ScriptArgs(entity.getGroupId(), EventType.EVENT_SELECT_OPTION,
                        entity.getConfigId(), req.getOptionId());
                args.uid = player.getUid();
                scene.getScriptManager().callEvent(args);
            }
            session
                    .getPlayer()
                    .getQuestManager()
                    .queueEvent(
                            QuestContent.QUEST_CONTENT_WORKTOP_SELECT, entity.getConfigId(), req.getOptionId());

            MissingDomainFallbackManager.handleSelectWorktopOption(
                    session.getPlayer().getScene(), entity, req.getOptionId());

            // Secret-realm entrance: the option enters the domain. This is the private-server F fallback;
            // officially it goes through the activity page EnterReq.
            if (entity instanceof EntityGadget leyGadget
                    && emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeGroupLoader
                            .isEntranceGadget(leyGadget)
                    && req.getOptionId()
                            == emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeGroupLoader
                                    .ENTER_OPTION_ID) {
                emu.grasscutter.game.activity.leylinechallenge.LeyLineChallengeEnterFlow.enter(
                        session.getPlayer(), 1, true);
            }
            retcode = Retcode.RET_SUCC;
        } finally {
            // Always send packet
            session.send(new PacketSelectWorktopOptionRsp(
                    req.getGadgetEntityId(), req.getOptionId(), retcode));
        }
    }
}
