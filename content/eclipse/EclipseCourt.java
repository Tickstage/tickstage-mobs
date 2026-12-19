package eclipse;

import dev.tickstage.mobs.MobLifecycleEvent;
import dev.tickstage.mobs.MobsApi;
import dev.tickstage.skill.core.CastHandle;
import dev.tickstage.skill.core.CastStatus;
import dev.tickstage.skill.paper.api.TickstageSkillApi;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import java.time.Duration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EclipseCourt extends JavaPlugin implements Listener {
    private static final int GOLD=0xffcf62, ICE=0x69f4ff, VIOLET=0xe6a0ff;
    private static final String BOSS="eclipse:heliarch", CORE="eclipse:anchor";
    private static final Map<String,String> TIPS=Map.of(
        "brand","离开脚下红圈，再横移躲矛",
        "lance","横移出窄扇面",
        "scythe","绕到背后或退出近身圈",
        "undertow","绕背，留意接下来的回斩",
        "comet","移出小红圈",
        "totality","集火破招 18 点  /  退到 16 格外",
        "afterglow","离开落点"
    );
    private record Cue(String name,String tip,int duration) {}
    private record Windup(CastHandle cast, Cue cue,int start) {}
    private final Map<String,Cue> cues=new HashMap<>();
    private final Map<UUID,Court> courts=new HashMap<>();
    private MobsApi mobs;
    private TickstageSkillApi.Subscription subscription;

    public void onEnable() {
        mobs=Objects.requireNonNull(Bukkit.getServicesManager().load(MobsApi.class));
        var skill=Objects.requireNonNull(Bukkit.getServicesManager().load(TickstageSkillApi.class));
        var root=Objects.requireNonNull(Bukkit.getPluginManager().getPlugin("TickstageSkill")).getDataFolder().toPath();
        TIPS.forEach((key,tip)->{
            var file=root.resolve("packs/eclipse/skills/"+key+".yml");
            var spec=YamlConfiguration.loadConfiguration(file.toFile());
            String ticks=spec.getString("cast.duration","");
            if(!ticks.matches("[1-9][0-9]*t")) throw new IllegalArgumentException(file.toString());
            cues.put("eclipse:"+key,new Cue(spec.getString("name",key),tip,Integer.parseInt(ticks.substring(0,ticks.length()-1))));
        });
        Bukkit.getPluginManager().registerEvents(this,this);
        subscription=skill.subscribeCasts(this::cast);
        Bukkit.getScheduler().runTaskTimer(this,()->courts.values().removeIf(c->!c.tick()),1,2);
    }

    public void onDisable() {
        if(subscription!=null) subscription.close();
        courts.values().forEach(Court::clear);
        courts.clear();
    }

    private static Component text(String s,int rgb) {return Component.text(s,TextColor.color(rgb));}

    private Court find(UUID id) {
        Court court=courts.get(id);
        if(court!=null) return court;
        if(!(Bukkit.getEntity(id) instanceof Mob boss)||!boss.isValid()||!BOSS.equals(mobs.inspect(id).map(MobsApi.Snapshot::template).orElse(""))) return null;
        court=new Court(boss);
        courts.put(id,court);
        return court;
    }

    @EventHandler public void life(MobLifecycleEvent event) {
        var state=event.snapshot();
        if(!BOSS.equals(state.template())) return;
        UUID id=state.id();
        switch(event.kind()) {
            case SPAWN -> find(id);
            case ENGAGE,PHASE -> {
                var c=find(id);
                if(c!=null) c.phase(state.phase());
            }
            case DISENGAGE,RESET -> {
                var c=courts.get(id);
                if(c!=null) {
                    c.windup=null;
                    c.brokenUntil=0;
                    c.linked=false;
                    c.fighting=false;
                    if(event.kind()==MobLifecycleEvent.Kind.RESET) c.marks.clear();
                    if(event.kind()==MobLifecycleEvent.Kind.RESET) c.phase="dawn";
                }
            }
            case REMOVE,UNLOAD,DEATH -> {
                var c=courts.remove(id);
                if(c!=null) c.clear();
            }
            default -> {}
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void death(org.bukkit.event.entity.EntityDeathEvent event) {
        Court c=courts.remove(event.getEntity().getUniqueId());
        if(c!=null) {
            c.victory();
            c.clear();
        }
    }

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void bond(EntityDamageByEntityEvent event) {
        if(event.getEntity() instanceof Player player) {
            Court source=courts.get(event.getDamager().getUniqueId());
            if(source!=null && source.fighting) {
                Mark mark=source.marks.get(player.getUniqueId());
                if(mark!=null && mark.level>0) event.setDamage(event.getDamage()*(1+0.5*mark.level));
            }
            return;
        }
        Court c=courts.get(event.getEntity().getUniqueId());
        if(c==null||!(event.getDamageSource().getCausingEntity() instanceof Player)) return;
        if(c.link()!=null) event.setDamage(event.getDamage()*0.35);
    }

    private void cast(CastStatus status) {
        CastHandle h=status.handle();
        Cue cue=cues.get(h.skillId());
        if(cue==null) return;
        if(h.skillId().equals("eclipse:comet")) {
            if(status.phase()==CastStatus.Phase.PREPARING && Bukkit.getEntity(h.owner()) instanceof Blaze star
                    && CORE.equals(mobs.inspect(h.owner()).map(MobsApi.Snapshot::template).orElse("")))
                star.getWorld().playSound(star.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.4f,1.5f);
            return;
        }
        Court c=find(h.owner());
        if(c==null) return;
        switch(status.phase()) {
            case PREPARING -> {
                c.windup=new Windup(h,cue,Bukkit.getCurrentTick());
                c.sound(h.skillId().equals("eclipse:totality")?Sound.ENTITY_WARDEN_SONIC_CHARGE:Sound.BLOCK_BEACON_POWER_SELECT,0.85f);
            }
            case RELEASED -> {
                if(c.windup!=null && c.windup.cast==h) c.windup=null;
                c.sound(Sound.ENTITY_GENERIC_EXPLODE,1.32f);
                c.burst(0.95,35);
            }
            case INTERRUPTED -> {
                if(c.windup!=null && c.windup.cast==h) {
                    c.windup=null;
                    c.brokenUntil=Bukkit.getCurrentTick()+40;
                    c.sound(Sound.BLOCK_GLASS_BREAK,0.55f);
                    c.burst(1.6,65);
                }
            }
            default -> { if(c.windup!=null && c.windup.cast==h) c.windup=null; }
        }
    }

    private static final class Mark {
        int level, exposure, channel;
        void step(Player p,boolean safe) {
            if(safe) {
                channel+=2;
                if(channel>=12){
                    if(level>0) {
                        p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.0f,1.6f);
                        p.spawnParticle(Particle.END_ROD,p.getLocation().add(0,1,0),24,0.3,0.5,0.3,0.04);
                    }
                    level=exposure=0;
                }
            } else {
                channel=0;
                if(level<3 && (exposure+=2)>=140) {
                    level++;
                    exposure=0;
                    p.playSound(p.getLocation(),Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,0.55f,0.7f+0.15f*level);
                }
            }
        }
    }

    private final class Court {
        final Mob boss;
        final List<BlockDisplay> halo=new ArrayList<>();
        String phase="dawn";
        Windup windup;
        int brokenUntil;
        boolean linked, fighting;
        final Map<UUID,Mark> marks=new HashMap<>();
        final List<Location> wells=new ArrayList<>();
        final Location home;
        Court(Mob boss) {
            this.boss=boss;
            home=boss.getLocation();
            for(int i=0;i<4;i++) {
                double a=i*Math.PI/2;
                wells.add(home.clone().add(11*Math.cos(a),0.08,11*Math.sin(a)));
            }
            var resistance=boss.getAttribute(org.bukkit.attribute.Attribute.KNOCKBACK_RESISTANCE);
            if(resistance!=null) resistance.setBaseValue(0.76);
            boss.setCanPickupItems(false);
            boss.setCustomNameVisible(false);
            var gear=boss.getEquipment();
            gear.setHelmet(new ItemStack(Material.GOLDEN_HELMET));
            gear.setChestplate(new ItemStack(Material.CHAINMAIL_CHESTPLATE));
            gear.setLeggings(new ItemStack(Material.GOLDEN_LEGGINGS));
            gear.setBoots(new ItemStack(Material.GOLDEN_BOOTS));
            gear.setItemInMainHand(new ItemStack(Material.GOLDEN_AXE));
            gear.setItemInOffHand(new ItemStack(Material.ECHO_SHARD));
            for(var slot: List.of(org.bukkit.inventory.EquipmentSlot.HAND,org.bukkit.inventory.EquipmentSlot.OFF_HAND,
                    org.bukkit.inventory.EquipmentSlot.FEET,org.bukkit.inventory.EquipmentSlot.LEGS,
                    org.bukkit.inventory.EquipmentSlot.CHEST,org.bukkit.inventory.EquipmentSlot.HEAD)) gear.setDropChance(slot,0);
        }

        void clear() {
            halo.forEach(Entity::remove);
            halo.clear();
        }
        void sound(Sound sound,float pitch) {boss.getWorld().playSound(boss.getLocation(),sound,1.3f,pitch);}
        void burst(double width,int count) {
            boss.getWorld().spawnParticle(Particle.END_ROD,boss.getLocation().add(0,1.6,0),count,width,0.8,width,0.08);
        }
        void phase(String id) {
            phase=id;
            fighting=true;
            linked=false;
            brokenUntil=0;
            clear();
            String line=switch(id){
                case "transit" -> "Ⅱ   双 星 牵 引";
                case "totality" -> "Ⅲ   永 夜 将 临";
                default -> "Ⅰ   拂 晓 之 印";
            };
            String tip=switch(id){
                case "transit" -> "击杀星使，或将二者拉开超过 10 格";
                case "totality" -> "永夜裁决可破招 · 其余招式请闪避";
                default -> "每 7 秒叠蚀痕，进入青色月井净化";
            };
            for(Player player:home.getNearbyPlayers(24))
                player.sendMessage(text("✦  "+line+"   ·   "+tip,color()));
            sound(Sound.BLOCK_END_PORTAL_SPAWN,1.45f);
            burst(1.3,48);
        }
        int color() {return switch(phase){case "transit"->ICE;case "totality"->VIOLET;default->GOLD;};}
        void announce(String title,String tip) {
            var message=Title.title(text(title,color()),text(tip,0xffefca),Title.Times.times(Duration.ofMillis(150),Duration.ofMillis(1100),Duration.ofMillis(350)));
            for(Player p:home.getNearbyPlayers(24)) p.showTitle(message);
        }
        void victory() {
            announce("日 蚀 已 终","赫曜陨落   ·   天衡台重见晨光");
            sound(Sound.UI_TOAST_CHALLENGE_COMPLETE,1);
            burst(2.2,110);
        }
        LivingEntity link() {
            if(!phase.equals("transit")) return null;
            for(UUID id:mobs.children(boss.getUniqueId())) {
                if(Bukkit.getEntity(id) instanceof LivingEntity e && e.isValid() && !e.isDead() &&
                   e.getWorld()==boss.getWorld() && e.getLocation().distanceSquared(boss.getLocation())<=100 &&
                   CORE.equals(mobs.inspect(id).map(MobsApi.Snapshot::template).orElse(""))) return e;
            }
            return null;
        }
        void ring(Location center,int tick) {
            Material gem=switch(phase) {
                case "transit"->Material.SEA_LANTERN;
                case "totality"->Material.AMETHYST_BLOCK;
                default->Material.OCHRE_FROGLIGHT;
            };
            double spin=tick*0.029;
            double radius=brokenUntil>tick?0.77:(windup==null?1.45:1.72);
            for(int i=0;i<27;i++){
                double angle=i*Math.PI/8+spin;
                double x=Math.cos(angle)*radius,y=Math.sin(angle)*radius;
                double yaw=Math.toRadians(center.getYaw());
                double back=0.61;
                double height=boss.getHeight()*0.71+y;
                if(i>=16 && i<22){
                    int tier=(i-16)/2;
                    x=(i%2==0?1:-1)*(0.58+tier*0.29);
                    height=boss.getHeight()*0.68+0.08*tier+Math.sin(tick*0.12)*0.05;
                    back=0.12;
                }else if(i>=22){
                    x=(i-24)*0.20;
                    height=boss.getHeight()+0.17+0.12*(i%2);
                    back=0;
                }
                var at=center.clone().add(Math.cos(yaw)*x+Math.sin(yaw)*back,height,Math.sin(yaw)*x-Math.cos(yaw)*back);
                at.setYaw(i<16?0:center.getYaw());
                at.setPitch(0);
                if(i>=halo.size()){
                    int index=i;
                    var display=boss.getWorld().spawn(at,BlockDisplay.class,e->{
                        e.setPersistent(false);
                        e.setGravity(false);
                        Material material=index<16?(index%2==0?gem:Material.GOLD_BLOCK)
                            :index<22?(index<18?Material.GILDED_BLACKSTONE:index<20?Material.GOLD_BLOCK:gem)
                            :index==24?gem:Material.GOLD_BLOCK;
                        e.setBlock(material.createBlockData());
                        e.setBrightness(new Display.Brightness(15,15));
                        e.setViewRange(0.6f);
                        e.setTeleportDuration(2);
                        float w=index%4==0?0.30f:0.17f;
                        float h=index%4==0?0.54f:0.22f;
                        if(index>=16 && index<22){w=0.26f;h=0.66f+(index-16)/2*0.16f;}
                        else if(index>=22){w=0.13f;h=index==24?0.78f:0.46f;}
                        Quaternionf rot=new Quaternionf().rotateZ(index<16?(float)Math.PI/4:index<22?(index%2==0?-0.6f:0.6f):(24-index)*0.21f);
                        var offset=rot.transform(new Vector3f(-w/2,-h/2,-w/2));
                        e.setTransformation(new Transformation(offset,rot,new Vector3f(w,h,w),new Quaternionf()));
                    });
                    halo.add(display);
                } else halo.get(i).teleport(at);
            }
        }
        boolean tick() {
            if(!boss.isValid()||boss.isDead()||boss.getWorld()!=home.getWorld()||mobs.inspect(boss.getUniqueId()).isEmpty()) {clear();return false;}
            int now=Bukkit.getCurrentTick();
            var players=home.getNearbyPlayers(26);
            if(now%100<2) marks.keySet().removeIf(id->Bukkit.getPlayer(id)==null);
            if(players.isEmpty()){if(!halo.isEmpty())clear();return true;}
            if(halo.stream().anyMatch(e->!e.isValid())) clear();
            var loc=boss.getLocation();
            ring(loc,now);
            var star=link();
            if(star!=null) {
                var start=loc.clone().add(0,2,0);
                Vector delta=star.getLocation().add(0,0.9,0).toVector().subtract(start.toVector());
                int count=(int)Math.ceil(delta.length()*3);
                delta.multiply(1.0/Math.max(count,1));
                var dust=new Particle.DustOptions(Color.fromRGB(ICE),1.15f);
                for(int i=0;i<count;i++) boss.getWorld().spawnParticle(Particle.DUST,start.add(delta),1,0,0,0,0,dust);
            }
            if(linked && star==null) sound(Sound.BLOCK_BEACON_DEACTIVATE,1.4f);
            linked=star!=null;
            if(!fighting) return true;
            if(now%6<2) {
                var dust=new Particle.DustOptions(Color.fromRGB(ICE),1.15f);
                for(Location well:wells) {
                    for(int i=0;i<18;i++) {
                        double angle=i*Math.PI/9+now*0.02;
                        well.getWorld().spawnParticle(Particle.DUST,well.clone().add(1.8*Math.cos(angle),0,1.8*Math.sin(angle)),1,0,0,0,0,dust);
                    }
                    well.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME,well,3,0.26,0.08,0.26,0.035);
                }
            }
            String hint=linked?"星链减伤 65%  ◆  ":"";
            if(windup!=null) {
                int age=now-windup.start;
                int n=Math.clamp(age*8/windup.cue.duration,0,8);
                if(windup.cast.skillId().equals("eclipse:totality")) {
                    double progress=Math.clamp((double)age/windup.cue.duration,0.,1.);
                    double r=2.6-progress*2.1;
                    var dust=new Particle.DustOptions(Color.fromRGB(VIOLET),1.38f);
                    for(int i=0;i<28;i++){
                        double a=age*0.13+Math.PI*i/14;
                        boss.getWorld().spawnParticle(Particle.DUST,loc.clone().add(r*Math.cos(a),boss.getHeight()+0.45+progress,r*Math.sin(a)),1,0,0,0,0,dust);
                    }
                    if(age%10<2) sound(Sound.BLOCK_AMETHYST_BLOCK_RESONATE,(float)(0.6+progress*1.2));
                }
                hint+=windup.cue.name+"  "+"▮".repeat(n)+"▯".repeat(8-n)+"  "+windup.cue.tip;
            } else if(brokenUntil>now) hint+="破招成功  ◆  趁机进攻";
            else if(linked) hint+="优先击杀司夜星使";
            else hint+="月井净化  ·  站定 0.6 秒";
            var message=text(hint,linked?ICE:color());
            for(var p:players) {
                if(!p.isValid()||p.isDead()||p.isInvulnerable()||p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE) continue;
                var at=p.getLocation();
                if(at.distanceSquared(home)>24*24) continue;
                var mark=marks.computeIfAbsent(p.getUniqueId(),unused->new Mark());
                boolean safe=wells.stream().anyMatch(w->Math.abs(w.getY()-at.getY())<=1.8 &&
                        Math.hypot(w.getX()-at.getX(),w.getZ()-at.getZ())<=1.8);
                mark.step(p,safe);
                var prefix=safe && mark.channel>=12 ? text("已净化  │  ",ICE) :
                    text("蚀痕 "+mark.level+"  │  ",mark.level==0?ICE:0xff8766);
                p.sendActionBar(prefix.append(message));
            }
            return true;
        }
    }
}
