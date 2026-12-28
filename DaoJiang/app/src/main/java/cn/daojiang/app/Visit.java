package cn.daojiang.app;


import java.util.*;
import static cn.daojiang.app.IslandService.now;

/** One foreground visit. Every action requires a new frame from the same game window. */
final class Visit {
    enum Step { OPEN, CLEAR, ADVISOR, LIST, SELECT, DETAIL, VERIFY, PRODUCTION, GRID, INFO, RESEARCH, AFTER_RESEARCH, EXIT }
    private final IslandService service;
    private final Plan plan;
    private final boolean dry;
    private Step step=Step.OPEN;
    private final Map<String,Integer> levels=new HashMap<>();
    private final Set<Integer> pages=new HashSet<>();
    private final Set<Scene.Point> tapped=new HashSet<>();
    private final List<String> notes=new ArrayList<>();
    private Scene scene;
    private Scene.Point pending;
    private Scene.Row best;
    private String wanted="";
    private boolean free,checking,verified,scanned,findingPlant,loggedIn,tryResearch;
    private int retry,page,stable,from,initialBusy,troop,seenHome;
    private long seconds,buildAt,labAt;
    private boolean permit,ownBuildingBusy;
    private int reconnects,previousLevel;
    private final Set<String> initialJobs=new HashSet<>();
    private final List<Scene.Row> candidates=new ArrayList<>();
    private final Set<String> skipped=new HashSet<>();
    private boolean entered;
    private long provisional;
    boolean canRetryNetwork(){return reconnects<2&&!checking&&step!=Step.AFTER_RESEARCH;}
    void reconnecting(){
        reconnects++;advance(Step.OPEN);scanned=false;loggedIn=false;findingPlant=false;best=null;
        pages.clear();levels.clear();candidates.clear();initialJobs.clear();seenHome=0;stable=0;entered=false;
        ownBuildingBusy|=verified;pending=null;
    }
    long recheckAt(){
        long due=now()+120000;
        if(provisional>now())due=provisional;
        if(buildAt>now())due=Math.min(due,buildAt);
        if(labAt>now())due=Math.min(due,labAt);
        return due;
    }
    private String target="";
    private static final String PLANT="原型部队工厂";

    Visit(IslandService service,int mode){
        this.service=service;plan=service.plan;dry=mode==Rules.PREVIEW;
        troop=plan.troop();
        long epoch=System.currentTimeMillis();
        long labLeft=plan.p.getLong("lab",0)-epoch, buildLeft=plan.p.getLong("build",0)-epoch;
        labAt=troop>=0&&labLeft>1500?now()+labLeft:0;
        buildAt=buildLeft>1000?now()+buildLeft:0;
        ownBuildingBusy=buildAt>0;
        tryResearch=troop>=0&&(dry||labAt<=now()+1500);
    }
    boolean checkIdle(){return !checking&&!scanned;}
    void retry(String reason){
        if(++retry>(step==Step.OPEN?25:4))fail(reason);
        else service.read(step==Step.OPEN?1300:750);
    }
    private String result(){
        return (dry?"预演 · ":"")+String.join(" · ",notes);
    }
    void fail(String why){
        notes.add(why);
        if(checking&&!verified){
            service.stop(result()+"，请核实后重启");
        }else if(step==Step.AFTER_RESEARCH)service.stop(result()+"，请核实工厂状态");
        else service.finishVisit(result(),Math.min(now()+300000,Rules.nextCheck(now(),buildAt,labAt,300000)));
    }
    private void done(){
        if(notes.isEmpty())notes.add("没有符合计划的升级");
        service.finishVisit(result(),Rules.nextCheck(now(),buildAt,troop>=0?labAt:0,1800000));
    }
    private void advance(Step next){step=next;retry=0;}
    private void tap(int x,int y,Step next,long ms){
        advance(next);service.gesture(x,y,y,60,ms);
    }
    private void scroll(boolean grid){
        retry=0;
        if(grid)service.gesture(513,442,169,560,850);
        else service.gesture(513,491,262,640,1100);
    }
    boolean allows(int x,int y,int endY){
        if(scene==null)return false;
        if(y!=endY)return x==513&&((scene.grid()&&y==442&&endY==169)||(scene.list()&&y==491&&endY==262));
        if(scene.detail()||scene.info()){
            if(x==979&&y==106)return true;
            if(scene.info())return x==860&&y==119;
            // Only the green ordinary-upgrade button. Never tap the left instant option.
            return !dry&&permit&&new Scene.Point(x,y).equals(scene.upgradeButton())&&plan.allowed(target,from)
                    &&(step==Step.VERIFY&&scene.confirm(from)||step==Step.AFTER_RESEARCH&&scene.researchConfirm(from));
        }
        if(scene.panel())return (x==990&&y==89)||(scene.advisor()&&x==659&&y==96)
                ||(scene.list()&&x==402&&scene.rows().stream().anyMatch(r->!r.busy()&&r.y()==y));
        if(scene.grid()||scene.factory())return x==1011&&y==82
                ||scene.factory()&&x==902&&y==87||scene.grid()&&new Scene.Point(x,y).equals(scene.troop(troop));
        if(scene.enterGame()!=null)return entered&&step==Step.OPEN&&new Scene.Point(x,y).equals(scene.enterGame());
        if(scene.login())return x==660&&y==491;
        if(!scene.home())return false;
        Scene.Point here=new Scene.Point(x,y);
        return here.equals(scene.assistant())||here.equals(scene.arrow())||here.equals(scene.factoryIcon())
                ||!dry&&step==Step.OPEN&&here.equals(pending)&&scene.drops().contains(here);
    }
    void process(Reader.Result d){
        scene=d.scene();permit=false;

        if(step==Step.EXIT||step==Step.CLEAR||step==Step.OPEN){
            if(scene.detail()||scene.info()){tap(979,106,step,690);return;}
            if(scene.panel()){tap(990,89,step,690);return;}
            if(scene.grid()||scene.factory()){tap(1011,82,step,690);return;}
            if(step==Step.EXIT){if(scene.home())done();else retry("等待退出详情");return;}
            if(step==Step.OPEN&&!entered&&!loggedIn&&"进入游戏".equals(d.action())&&scene.enterGame()!=null){
                entered=true;
                Scene.Point point=scene.enterGame();
                service.say("进入游戏");tap(point.x(),point.y(),step,1350);return;
            }
            if(step==Step.OPEN&&!loggedIn&&scene.login()&&d.action().matches("登[陆录]岛屿")){
                loggedIn=true;service.say("登陆岛屿");tap(660,491,step,3300);return;
            }
            if(!scene.home()){retry("未识别到主岛");return;}
            if(step==Step.OPEN){
                if(seenHome++==0){service.read(2600);return;}
                if(!dry&&tapped.size()<18){
                    Scene.Point drop=scene.drops().stream().filter(p->tapped.stream().noneMatch(
                            v->Math.abs(v.x()-p.x())<10&&Math.abs(v.y()-p.y())<10)).findFirst().orElse(null);
                    if(drop!=null){
                        if(!drop.equals(pending)){pending=drop;service.read(425);return;}
                        tapped.add(drop);service.say("收取主岛产出 · "+tapped.size());
                        tap(drop.x(),drop.y(),Step.OPEN,590);pending=null;return;
                    }
                }
                if(!tapped.isEmpty())notes.add("点选 "+tapped.size()+" 处陆地产出");
            }
            showList();return;
        }
        switch(step){
            case ADVISOR -> {
                if(!scene.advisor()){retry("未识别到助手");return;}
                if(checkIdle())free=d.free()&&!ownBuildingBusy;
                tap(659,96,Step.LIST,650);
            }
            case LIST -> list(d);
            case SELECT -> {
                if(findingPlant&&scene.busyFactory()){
                    long wait=d.seconds()>0?d.seconds()+65:300;
                    labAt=now()+wait*1000;
                    plan.p.edit().putLong("lab",System.currentTimeMillis()+wait*1000).apply();
                    notes.add(d.seconds()>0?"工厂研究中，剩余 "+Rules.duration(d.seconds()):"工厂研究中，稍后复查");
                    exit();return;
                }
                Scene.Point button=findingPlant?scene.factoryIcon():scene.arrow();
                if(button==null){retry("未找到"+wanted+"的操作入口");return;}
                tap(button.x(),button.y(),findingPlant?Step.PRODUCTION:Step.DETAIL,820);
            }
            case DETAIL,RESEARCH -> detail(d,step==Step.RESEARCH);
            case VERIFY -> {
                if(!scene.home()){retry("未确认开工");return;}
                showList();
            }
            case PRODUCTION -> {
                if(!scene.factory()){retry("工厂当前不可用");return;}
                tap(902,87,Step.GRID,750);
            }
            case GRID -> {
                if(!scene.grid()){retry("未看到兵种列表");return;}
                Scene.Point button=scene.troop(troop);
                if(button==null&&troop>=8&&scene.troop(0)!=null){scroll(true);return;}
                if(button==null){retry("兵种位置发生变化");return;}
                tap(button.x(),button.y(),Step.INFO,700);
            }
            case INFO -> {
                if(!scene.info()||!Plan.title(troop).equals(d.name())){retry("兵种名称未确认");return;}
                target=Plan.TROOPS[troop];
                tap(860,119,Step.RESEARCH,690);
            }
            case AFTER_RESEARCH -> {
                if(!scene.busyFactory()){
                    if(++retry<=3){service.read(1100);return;}
                    service.stop(result()+" · 研究状态未确认，请查看工厂");return;
                }
                labAt=provisional;
                plan.p.edit().putLong("lab",System.currentTimeMillis()+Math.max(0,labAt-now())).apply();
                notes.add(target+"研究已开始，"+Rules.duration(seconds));exit();
            }
            default -> fail("界面变化");
        }
    }
    private void exit(){advance(Step.EXIT);service.read(450);}
    private void showList(){
        pages.clear();page=0;
        service.say(checking?"核对施工队列":"查看建筑列表");
        Scene.Point point=scene.assistant();
        if(point==null){retry("未找到岛上助手");return;}
        tap(point.x(),point.y(),Step.ADVISOR,735);
    }
    private void list(Reader.Result d){
        if(!scene.list()){retry("找不到建筑列表");return;}
        int busy=0;
        for(Scene.Row row:d.rows())if(row.busy())busy++;
        if(checking){
            boolean match=d.rows().stream().anyMatch(r->r.busy()&&r.name().equals(target)&&r.level()==from);
            if(!match||initialJobs.contains(target)||busy<=initialBusy){
                retry("未看到目标建筑新增的升级队列");return;
            }
            verified=true;checking=false;buildAt=provisional;
            plan.p.edit().putLong("build",System.currentTimeMillis()+Math.max(0,buildAt-now())).apply();
            notes.add(target+" "+from+"→"+(from+1)+" 已开工，"+Rules.duration(seconds));
            service.say(target+"已开工");
            // Other construction slots must not shorten our own timer.
            nextResearch();return;
        }
        if(!scanned&&page==0){
            initialBusy=busy;
            for(Scene.Row r:d.rows())if(r.busy()){
                initialJobs.add(r.name());
                if(!"登陆艇".equals(r.name()))free=false;
            }
            if(!free&&busy>0&&!ownBuildingBusy)buildAt=now()+(d.seconds()>0?d.seconds():300)*1000+4000;
            if(!dry&&!free&&initialBusy>0&&plan.p.contains("seen")){
                notes.add("等待建筑工人");
                scanned=true;
                if(!tryResearch){exit();return;}
                findingPlant=true;wanted=PLANT;
            }
        }
        boolean end=!pages.add(scene.pageKey())||++page>8;
        for(Scene.Row row:d.rows()){
            if(!Plan.KNOWN.contains(row.name())||row.level()<=0)continue;
            if(!scanned)levels.merge(row.name(),row.level(),Math::min);
            if(row.busy())continue;
            if(scanned&&wanted.equals(row.name())&&(findingPlant||row.level()==best.level())){
                if(!findingPlant){from=row.level();target=row.name();}
                service.say(findingPlant?"进入原型部队工厂":"核对"+target);
                tap(402,row.y(),Step.SELECT,1480);return;
            }
            if(!scanned&&plan.allowed(row.name(),row.level())&&!initialJobs.contains(row.name()))
                candidates.add(row);
        }
        if(!end){scroll(false);return;}
        if(scanned){notes.add("未找到"+wanted);if(findingPlant)exit();else nextResearch();return;}
        if(levels.isEmpty()){fail("无法读取建筑名称和等级");return;}
        plan.save(levels);scanned=true;
        best=choose();
        if(best!=null&&(free||dry)){
            wanted=best.name();
            advance(Step.CLEAR);service.read(420);return;
        }
        notes.add(best==null?"未发现未达上限的已选建筑":"工人忙或空闲状态未确认");
        if(!free&&buildAt==0)buildAt=now()+300000;
        nextResearch();
    }
    private Scene.Row choose(){
        return candidates.stream().filter(row->!skipped.contains(row.name())&&plan.allowed(row.name(),row.level()))
                .min(Comparator.comparingInt(r->plan.rank(r.name(),r.level()))).orElse(null);
    }
    private void skipBuilding(){
        notes.add(target+"未确认可用普通资源升级");
        skipped.add(target);stable=0;
        best=choose();
        if(best==null||skipped.size()>=3){
            buildAt=now()+300000;nextResearch();return;
        }
        wanted=best.name();
        advance(Step.CLEAR);service.read(400);
    }
    private void nextResearch(){
        if(!tryResearch){exit();return;}
        wanted=PLANT;findingPlant=true;stable=0;
        advance(Step.CLEAR);service.read(420);
    }
    private void detail(Reader.Result d,boolean lab){
        if(!scene.detail()){retry("无法读取升级详情");return;}
        int to=scene.digit(815,155,43,33,Scene.GREEN);
        if(lab)from=scene.currentLevel();
        if(lab&&troop==12&&!scene.flameTitle()){retry("请核对战车图标");return;}
        if(!(lab?Plan.title(troop):target).equals(d.name())||to!=from+1||from<1){
            retry("名称或等级不一致");return;
        }
        if(lab)plan.p.edit().putInt("at."+target,from).apply();
        if(!plan.allowed(target,from)){
            notes.add(target+"已达上限或未选");
            if(lab&&plan.troop()>=0)labAt=now()+30000;
            exit();return;
        }
        if(!Rules.permitted(from,d.seconds(),d.action())||!(lab?scene.researchConfirm(from):scene.confirm(from))){
            if(!lab&&!dry&&!checking&&retry>=2){skipBuilding();return;}
            retry((lab?"研究":"普通升级")+"条件未通过 "+(d.seconds()==0?"未识别时长":!"升级".equals(d.action())?"未识别按钮":"请核对资源"));return;
        }
        if(stable==0){previousLevel=from;seconds=d.seconds();stable=1;service.read(510);return;}
        if(seconds!=d.seconds()||from!=previousLevel){fail("两次读到的时间不一致");return;}
        String action=target+" "+from+"→"+to+" · "+Rules.duration(seconds);
        service.say(action);
        if(dry){
            if(scene.upgradeButton()==null){fail("没有识别到普通升级按钮");return;}
            notes.add(action);
            if(lab)exit();else nextResearch();
            return;
        }
        long wait=seconds*1000+5500;
        Scene.Point button=scene.upgradeButton();
        if(button==null){fail("没有识别到普通升级按钮");return;}
        provisional=now()+wait;
        if(!lab)checking=true;
        permit=true;tap(button.x(),button.y(),lab?Step.AFTER_RESEARCH:Step.VERIFY,2300);
    }
}
