package myau;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import myau.command.CommandManager;
import myau.command.commands.BindCommand;
import myau.command.commands.ConfigCommand;
import myau.command.commands.DenickCommand;
import myau.command.commands.EnemyCommand;
import myau.command.commands.FriendCommand;
import myau.command.commands.HelpCommand;
import myau.command.commands.HideCommand;
import myau.command.commands.ItemCommand;
import myau.command.commands.ListCommand;
import myau.command.commands.ModuleCommand;
import myau.command.commands.PlayerListCommand;
import myau.command.commands.ShowCommand;
import myau.command.commands.ToggleCommand;
import myau.command.commands.UsernameCommand;
import myau.command.commands.VclipCommand;
import myau.config.Config;
import myau.event.EventManager;
import myau.management.BlinkManager;
import myau.management.EnemyManager;
import myau.management.FloatManager;
import myau.management.FriendManager;
import myau.management.HurtTimeTracker;
import myau.management.LagManager;
import myau.management.LagRangeManager;
import myau.management.PacketStateTracker;
import myau.management.RotationManager;
import myau.module.Module;
import myau.module.ModuleManager;
import myau.module.modules.*;
import myau.property.Property;
import myau.property.PropertyManager;

public class Myau {
    public static String clientName;
    public static EventManager eventManager;
    public static RotationManager rotationManager;
    public static FloatManager floatManager;
    public static HurtTimeTracker hurtTimeTracker;
    public static BlinkManager blinkManager;
    public static LagManager lagManager;
    public static LagRangeManager lagRangeManager;
    public static PacketStateTracker packetStateTracker;
    public static FriendManager friendManager;
    public static EnemyManager enemyManager;
    public static PropertyManager propertyManager;
    public static ModuleManager moduleManager;
    public static CommandManager commandManager;

    public static void init() {
        clientName = "&7[&cM&6y&ea&au&7]&r ";
        eventManager = new EventManager();
        rotationManager = new RotationManager();
        floatManager = new FloatManager();
        hurtTimeTracker = new HurtTimeTracker();
        blinkManager = new BlinkManager();
        lagManager = new LagManager();
        lagRangeManager = new LagRangeManager();
        packetStateTracker = new PacketStateTracker();
        friendManager = new FriendManager();
        enemyManager = new EnemyManager();
        propertyManager = new PropertyManager();
        moduleManager = new ModuleManager();
        commandManager = new CommandManager();

        eventManager.register(rotationManager);
        eventManager.register(floatManager);
        eventManager.register(hurtTimeTracker);
        eventManager.register(blinkManager);
        eventManager.register(lagManager);
        eventManager.register(lagRangeManager);
        eventManager.register(packetStateTracker);
        eventManager.register(friendManager);
        eventManager.register(enemyManager);
        eventManager.register(propertyManager);
        eventManager.register(moduleManager);
        eventManager.register(commandManager);

        Module[] modules = new Module[]{
            new AimAssist(), new AntiBot(), new AntiDebuff(), new AntiFireball(), new AntiObbyTrap(),
            new AntiObfuscate(), new AntiVoid(), new AutoBedDef(), new AutoBlockIn(), new AutoClicker(),
            new AutoGapple(), new AutoHeadHitter(), new AutoHeal(), new AutoHypixel(), new AutoSwap(),
            new AutoTool(), new BackTrack(), new BedESP(), new BedNuker(), new BedTracker(),
            new Blink(), new Chams(), new ChestAura(), new ChestESP(), new ChestStealer(),
            new ClientSpoofer(), new Criticals(), new Displace(), new Eagle(), new ESP(),
            new FakeLag(), new FastPlace(), new FlagDetector(), new Fly(), new Fullbright(),
            new GhostHand(), new HitBox(), new HitSelect(), new HUD(), new Indicators(),
            new InvManager(), new InvWalk(), new ItemESP(), new Jesus(), new KeepSprint(),
            new KillAura(), new KnockbackDelay(), new LagRange(), new LightningTracker(), new LongJump(),
            new MCF(), new MoreKB(), new NameTags(), new NickHider(), new NoFall(),
            new NoHitDelay(), new NoHurtCam(), new NoJumpDelay(), new NoRotate(), new NoSlow(),
            new Reach(), new Refill(), new SafeWalk(), new Scaffold(), new SCA(),
            new Spammer(), new Speed(), new SpeedMine(), new Sprint(), new TargetHUD(),
            new TargetStrafe(), new ThrowAura(), new Timer(), new TimerRange(), new Tracers(),
            new Trajectories(), new Velocity(), new ViewClip(), new WTap(), new Xray()
        };

        for (Module module : modules) {
            moduleManager.modules.put(module.getClass(), module);
            ArrayList<Property<?>> moduleProperties = new ArrayList<>();
            for (Field field : module.getClass().getDeclaredFields()) {
                field.setAccessible(true);
                try {
                    Object value = field.get(module);
                    if (value instanceof Property) {
                        Property<?> property = (Property<?>) value;
                        moduleProperties.add(property);
                        property.registerTo(module);
                    }
                } catch (IllegalAccessException ignored) {
                }
            }
            ArrayList<Property<?>> extraProperties = new ArrayList<>();
            module.collectProperties(extraProperties);
            for (Property<?> property : extraProperties) {
                moduleProperties.add(property);
                property.registerTo(module);
            }
            propertyManager.properties.put(module.getClass(), moduleProperties);
            if (module.isEnabled()) {
                module.onEnabled();
            }
            eventManager.register(module);
        }

        commandManager.commands.addAll(Arrays.asList(
            new BindCommand(), new ConfigCommand(), new DenickCommand(), new EnemyCommand(), new FriendCommand(),
            new HelpCommand(), new HideCommand(), new ItemCommand(), new ListCommand(), new PlayerListCommand(),
            new ModuleCommand(), new ShowCommand(), new ToggleCommand(), new UsernameCommand(), new VclipCommand()
        ));

        friendManager.load();
        enemyManager.load();

        Config defaultConfig = new Config("default");
        if (!defaultConfig.load()) {
            defaultConfig.save();
        }
    }
}
