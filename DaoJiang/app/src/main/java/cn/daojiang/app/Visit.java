package cn.daojiang.app;


import java.util.*;
import static cn.daojiang.app.IslandService.now;

/** One foreground visit. Every action requires a new frame from the same game window. */
final class Visit {
    enum Step { OPEN, CLEAR, ADVISOR, LIST, SELECT, DETAIL, VERIFY, PRODUCTION, GRID, INFO, RESEARCH, AFTER_RESEARCH, BUILD_MENU, PLACE, CANCEL_NEW, CHECK_NEW, ARM_GRID, ARM_INFO, ARM_DETAIL, ARM_VERIFY, EXIT }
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
    private List<Scene.Row> visibleRows=Collections.emptyList();
    private final List<String> buildings=new ArrayList<>();
    private String wanted="";
    private boolean free,checking,verified,findingPlant,loggedIn,tryResearch;
    private int retry,page,stable,from,initialBusy,troop,seenHome;
    private long seconds,buildAt,labAt;
    private boolean permit,ownBuildingBusy;
    private int reconnects,previousLevel;
    private final Set<String> initialJobs=new HashSet<>();
    private final Set<String> skipped=new HashSet<>();
    private boolean entered;
    private long provisional,armAt,observedArmory;
    private long captured,armCaptured,retryAt;
    private int clockReads,nearFinishReads;
    private boolean waitingForBuilder;
    private final Map<String,Integer> sourceTabs=new HashMap<>();
    private final Set<String> missing=new HashSet<>();
    private Catalog.Offer offer;
    private Placement placement;
    private boolean constructing;
    private int seek;
    private int turns,menus,lists;
    private int armIndex,armScrolls,offerCloses;
    private boolean backToRow,hasArmLink,findingArmory,armDone,buildingDone,plantDone;
    private Scene.Point link;
    private String armTarget;
    private final Set<String> armSkipped=new HashSet<>();
    private int previousGrid;
    private final List<String> startedOrder;
    private final boolean single;
    String buildTarget(){return step==Step.BUILD_MENU?wanted:"";}
    boolean needsResolution(){
        return checking||step==Step.AFTER_RESEARCH||step==Step.ARM_VERIFY
                ||step==Step.PLACE||step==Step.CANCEL_NEW;
    }
    boolean canSlideCatalog(){return (step==Step.BUILD_MENU||step==Step.CHECK_NEW)&&scene!=null&&Catalog.menu(scene);}
    boolean canRetryNetwork(){return reconnects<2&&!needsResolution();}
    void reconnecting(){
        reconnects++;advance(Step.OPEN);loggedIn=false;findingPlant=false;backToRow=false;hasArmLink=false;
        pages.clear();levels.clear();initialJobs.clear();seenHome=0;stable=0;entered=false;
        ownBuildingBusy|=verified;pending=null;findingArmory=false;
        constructing=false;offer=null;placement=null;missing.clear();sourceTabs.clear();
    }
    long recheckAt(){
        return deadline(Rules.RETRY_MS);
    }
    private String target="";
    private static final String PLANT="原型部队工厂";

    Visit(IslandService service,int mode,String previewKey,boolean manual){
        this.service=service;plan=service.plan;dry=mode==Rules.PREVIEW;
        // A manual visit re-reads busy queues without erasing their timers.
        boolean refresh=dry||manual;
        single=dry&&Plan.BUILDINGS.contains(previewKey);
        startedOrder=single?Collections.singletonList(previewKey):plan.ordered();
        for(String key:startedOrder)if(Plan.BUILDINGS.contains(key))buildings.add(key);
        troop=single?-1:plan.troop();
        long epoch=System.currentTimeMillis();
        long labLeft=plan.p.getLong("lab",0)-epoch, buildLeft=plan.p.getLong("build",0)-epoch;
        long armLeft=plan.p.getLong("armory",0)-epoch;
        if(startedOrder.stream().anyMatch(Plan.ARMORY::contains)&&armLeft>1500)armAt=now()+armLeft;
        armDone=!refresh&&!Rules.dueSoon(armLeft);
        labAt=troop>=0&&labLeft>1500?now()+labLeft:0;
        buildAt=buildLeft>1000&&wantsBuilding()?now()+buildLeft:0;
        // The player can finish or start a different job between visits.
        // A cached construction time is not evidence that the worker is busy.
        buildingDone=buildings.isEmpty();
        tryResearch=troop>=0&&(refresh||Rules.dueSoon(labLeft));
    }
    boolean checkIdle(){return !checking&&!buildingDone&&!findingArmory&&!findingPlant;}
    private boolean wantsBuilding(){return !buildings.isEmpty();}
    void retry(String reason){
        if(++retry>(step==Step.OPEN?45:4)){
            // An unavailable entry must not block the other queues. A submitted
            // but unverified action still takes the hard stop path below.
            if(!checking&&(step==Step.SELECT||step==Step.DETAIL||step==Step.ARM_GRID
                    ||step==Step.ARM_INFO||step==Step.ARM_DETAIL||step==Step.GRID
                    ||step==Step.INFO||step==Step.PRODUCTION||step==Step.RESEARCH)){
                notes.add(reason);
                if(findingArmory)armDone=true;
                else if(findingPlant)plantDone=true;
                else skipped.add(wanted);
                next();
            }else fail(reason);
        }
        else service.read(step==Step.OPEN?1300:750);
    }
    private String result(){
        return (dry?"预演 · ":"")+String.join(" · ",notes)+(dry?"\n建造菜单 "+menus+" 次 · 建筑列表 "+lists+" 次 · 翻页 "+turns+" 次":"");
    }
    void fail(String why){
        notes.add(why);
        if(checking&&!verified){
            service.stop(result()+"，请核实后重启");
        }else if(step==Step.AFTER_RESEARCH||step==Step.ARM_VERIFY)service.stop(result()+"，请核实研究状态");
        else service.finishVisit(result(),deadline(Rules.RETRY_MS));
    }
    private long deadline(long fallback){
        long time=now();
        boolean wantsArm=startedOrder.stream().anyMatch(k->Plan.ARMORY.contains(k)
                &&plan.p.getInt("at."+k,0)<plan.limit(k));
        long due=Rules.nextVisit(time,fallback,wantsBuilding()?buildAt:0,
                plan.troop()>=0?labAt:0,wantsArm?armAt:0);
        if(retryAt>0)due=Math.min(due,retryAt);
        if((wantsBuilding()&&buildAt==0)||(plan.troop()>=0&&labAt==0)||(wantsArm&&armAt==0))
            due=Math.min(due,time+fallback);
        return due;
    }
    private void retryClock(){
        long due=now()+Rules.RETRY_MS;
        if(retryAt==0||retryAt>due)retryAt=due;
    }
    private void done(){
        if(notes.isEmpty())notes.add("没有符合计划的升级");
        service.finishVisit(result(),deadline(1800000));
    }
    private void advance(Step next){step=next;retry=0;}
    private void tap(int x,int y,Step next,long ms){
        advance(next);service.gesture(x,y,y,60,ms);
    }
    private void scroll(boolean grid){
        retry=0;
        if(grid)service.gesture(513,442,169,560,850);
        else {turns++;service.gesture(513,491,262,640,970);}
    }
    boolean allows(int x,int y,int endY){
        if(scene==null)return false;
        Scene.Point here=new Scene.Point(x,y);
        if(Catalog.menu(scene)){
            if(y!=endY)return false;
            if(step==Step.PLACE&&constructing&&offer!=null&&here.equals(offer.point()))
                return mayBuild()&&Placement.ordinaryCard(scene,x)&&Catalog.tab(scene)==sourceTabs.getOrDefault(wanted,-1);
            if(x==660&&y==168)return true;
            for(int i=0;i<3;i++)if(here.equals(Catalog.tabButton(i)))return true;
            return false;
        }
        if(placement!=null&&(step==Step.CANCEL_NEW||step==Step.CHECK_NEW)){
            Placement live=Placement.find(scene);
            return y==endY&&placement.matches(live)&&live.allows(here,dry||service.pausing(),permit&&checking&&mayBuild());
        }
        if(Armory.grid(scene)){
            if(y!=endY)return x==513&&y==453&&endY==186;
            return x==965&&y==105||step==Step.ARM_INFO&&Armory.icons(scene).contains(here);
        }
        if(scene.rewardOffer())return x==976&&y==109&&offerCloses==1;
        if(y!=endY)return x==513&&((scene.grid()&&y==442&&endY==169)||(scene.list()&&step==Step.LIST&&(y==491&&endY==262||backToRow&&y==262&&endY==491)));
        if(scene.detail()||scene.info()){
            if(x==979&&y==106)return true;
            if(scene.info())return x==860&&y==119;
            // Only the green ordinary-upgrade button. Never tap the left instant option.
            return !dry&&permit&&new Scene.Point(x,y).equals(scene.upgradeButton())&&plan.allowed(target,from)
                    &&(step==Step.VERIFY&&scene.confirm(from)||step==Step.AFTER_RESEARCH&&scene.researchConfirm(from)
                    ||step==Step.ARM_VERIFY&&Plan.ARMORY.contains(target)&&Armory.confirm(scene,from));
        }
        if(scene.panel())return (step==Step.SELECT&&findingArmory&&scene.advisor()&&here.equals(link))||(x==990&&y==89)||(scene.advisor()&&x==659&&y==96)
                ||(scene.list()&&step==Step.SELECT&&x==402&&visibleRows.stream().anyMatch(r->!r.busy()&&r.y()==y&&r.name().equals(wanted)
                        &&(findingPlant||findingArmory||r.level()==from&&from<plan.limit(wanted))));
        if(scene.grid()||scene.factory())return x==1011&&y==82
                ||scene.factory()&&x==902&&y==87||scene.grid()&&new Scene.Point(x,y).equals(scene.troop(troop));
        if(scene.enterGame()!=null)return entered&&step==Step.OPEN&&new Scene.Point(x,y).equals(scene.enterGame());
        if(scene.login())return x==660&&y==491;
        if(!scene.home())return false;
        return (step==Step.BUILD_MENU||step==Step.CHECK_NEW)&&here.equals(Catalog.hammer(scene))
                ||step==Step.ARM_GRID&&here.equals(Armory.magnifier(scene))
                ||here.equals(scene.assistant())||here.equals(scene.arrow())||here.equals(scene.factoryIcon())
                ||!dry&&step==Step.OPEN&&here.equals(pending)&&scene.drops().contains(here);
    }
    void process(Reader.Result d,long capturedAt){
        captured=capturedAt;
        scene=d.scene();permit=false;link=d.armoryLink();visibleRows=d.rows();
        if(link!=null)hasArmLink=true;
        if(!single&&!startedOrder.equals(plan.ordered())&&!needsResolution()){
            if(plan.selected()==0)service.stop("没有勾选项目");
            else service.finishVisit("计划已变更，按新顺序重新检查",now()+12000);
            return;
        }

        if(step==Step.EXIT||step==Step.CLEAR||step==Step.OPEN){
            // If the user already opened the builder list, use it before leaving.
            if(step==Step.OPEN&&scene.list()&&wantsBuilding()&&!buildingDone){
                Scene.Row job=busyRow(d.rows());
                if(job!=null&&job.seconds()>0&&!Rules.dueSoon(job.seconds()*1000)){
                    recordConstruction(job,Rules.busyUntil(captured,0,job.seconds()));
                    notes.add(job.title()+" 正在升级");buildingDone=ownBuildingBusy=true;
                }
            }
            if(Armory.grid(scene)){tap(965,105,step,730);return;}
            if(Catalog.menu(scene)){
                tap(660,168,step,820);
                return;
            }
            if(step==Step.OPEN&&scene.rewardOffer()&&offerCloses==0&&"观看广告".equals(d.action())){
                offerCloses++;tap(976,109,step,950);return;
            }
            if(scene.detail()||scene.info()){tap(979,106,step,690);return;}
            if(scene.panel()){tap(990,89,step,690);return;}
            if(scene.grid()||scene.factory()){tap(1011,82,step,690);return;}
            if(step==Step.EXIT){if(scene.home())done();else retry("等待退出详情");return;}
            if(!Edition.INTERNATIONAL&&step==Step.OPEN&&!entered&&!loggedIn&&"进入游戏".equals(d.action())&&scene.enterGame()!=null){
                entered=true;
                Scene.Point point=scene.enterGame();
                service.say("进入游戏");tap(point.x(),point.y(),step,1350);return;
            }
            if(!Edition.INTERNATIONAL&&step==Step.OPEN&&!loggedIn&&scene.login()&&d.action().matches("登[陆录]岛屿")){
                loggedIn=true;service.say("登陆岛屿");tap(660,491,step,3300);return;
            }
            if(!scene.home()){retry("未识别到主岛");return;}
            if(Placement.find(scene)!=null){fail("主岛正在摆放建筑，请先处理");return;}
            if(constructing&&step==Step.CLEAR){
                Scene.Point hammer=Catalog.hammer(scene);
                if(hammer==null){skipNew("未找到建造入口");return;}
                menus++;tap(hammer.x(),hammer.y(),Step.BUILD_MENU,900);return;
            }
            if(step==Step.OPEN){
                if(seenHome++==0){service.read(dry?650:1450);return;}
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
                if(buildingDone){
                    next();return;
                }
            }
            if(findingArmory&&Armory.magnifier(scene)!=null){openArmory(d);return;}
            showList();return;
        }
        switch(step){
            case BUILD_MENU -> seekCard(d);
            case PLACE -> place();
            case CANCEL_NEW -> {
                if(!scene.home()||Placement.find(scene)!=null){retry("请核对是否退出摆放");return;}
                notes.add(wanted+"可新建 · "+Rules.duration(seconds)+"，已取消摆放");
                buildingDone=true;next();
            }
            case CHECK_NEW -> checkNew(d);
            case ARM_GRID -> armGrid();
            case ARM_INFO -> armInfo(d);
            case ARM_DETAIL -> detail(d,true);
            case ARM_VERIFY -> {
                if(!Armory.busy(scene)&&!(Armory.magnifier(scene)!=null&&d.seconds()>0)){
                    if(++retry<=3){service.read(1150);return;}
                    service.stop(result()+" · 请核对研究所状态");return;
                }
                armAt=provisional;armDone=true;
                remember("armory",armAt);notes.add(target+"研究已开始，"+Rules.duration(seconds));
                next();
            }
            case ADVISOR -> {
                if(!scene.advisor()){retry("未识别到助手");return;}
                if(checkIdle())free=d.free();
                if(findingArmory&&link!=null){plan.p.edit().remove("entry.研究所").remove("state.研究所").apply();tap(link.x(),link.y(),Step.SELECT,1400);return;}
                lists++;tap(659,96,Step.LIST,650);
            }
            case LIST -> list(d);
            case SELECT -> {
                if(findingArmory){openArmory(d);return;}
                if(findingPlant&&scene.busyFactory()){
                    labAt=Rules.busyUntil(captured,labAt,d.seconds());
                    if(labAt==0)retryClock();
                    if(d.seconds()>0)remember("lab",labAt);
                    notes.add(labAt>0?"工厂研究中":"工厂研究中，时间未读清");
                    plantDone=true;next();return;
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
                labAt=Rules.busyUntil(captured,provisional,d.seconds());
                remember("lab",labAt);
                notes.add(target+"研究已开始，"+Rules.duration(seconds));plantDone=true;next();
            }
            default -> fail("界面变化");
        }
    }
    private void exit(){advance(Step.EXIT);service.read(450);}
    private void showList(){
        pages.clear();page=0;backToRow=false;
        if(!checking&&!findingArmory&&!findingPlant)levels.clear();
        service.say(checking?"核对施工队列":"查看建筑列表");
        Scene.Point point=scene.assistant();
        if(point==null){retry("未找到岛上助手");return;}
        tap(point.x(),point.y(),Step.ADVISOR,735);
    }
    private static Scene.Row busyRow(List<Scene.Row> rows){
        Scene.Row first=null;
        for(Scene.Row row:rows){
            if(!row.busy())continue;
            if(first==null||row.seconds()>0&&(first.seconds()==0||row.seconds()<first.seconds()))first=row;
        }
        return first;
    }
    private void recordConstruction(Scene.Row row,long due){
        buildAt=due;
        long left=due-now();
        plan.construction(row,left>0?System.currentTimeMillis()+left:0);
    }
    private boolean observeWorker(Reader.Result d,boolean research){
        Scene.Row job=busyRow(d.rows());
        if(job==null){
            if(research||page>0)return false;
            if(waitingForBuilder){
                // The timer disappeared. Ask the advisor for a fresh free-worker
                // signal before selecting any upgrade, never infer it from time.
                waitingForBuilder=false;
                tap(990,89,Step.CLEAR,640);
                return true;
            }
            if(free){
                ownBuildingBusy=false;
                if(buildAt>0||plan.p.contains("build"))recordConstruction(null,0);
            }else if(clockReads++<2){
                service.say("核对工人状态");service.read(570);return true;
            }
            return false;
        }
        free=false;ownBuildingBusy=true;
        boolean same=plan.matchesConstruction(job);
        long finish=Rules.busyUntil(captured,same?buildAt:0,job.seconds());
        if((job.seconds()==0||job.name().isEmpty())&&clockReads++<2){
            service.say("重读建筑计时");service.read(560);return true;
        }
        if(job.name().isEmpty()&&same&&finish>0){
            job=new Scene.Row(job.y(),job.level(),true,plan.p.getString("build.name",""),job.seconds());
        }
        recordConstruction(job,finish);
        if(!dry&&!research&&finish>0&&Rules.dueSoon(finish-now())&&nearFinishReads++<2){
            waitingForBuilder=true;
            service.say(job.name()+"即将完工");
            service.read(Math.max(450,finish-now()+350));return true;
        }
        if(finish<=0&&wantsBuilding())retryClock();
        return false;
    }
    private void list(Reader.Result d){
        if(!scene.list()){retry("找不到建筑列表");return;}
        int busy=0;
        for(Scene.Row row:d.rows())if(row.busy())busy++;
        if(checking){
            Scene.Row match=d.rows().stream().filter(r->r.busy()&&r.name().equals(target)&&r.level()==from)
                    .findFirst().orElse(null);
            if(match==null||initialJobs.contains(target)||busy<=initialBusy){
                retry("未看到目标建筑新增的升级队列");return;
            }
            verified=true;checking=false;
            recordConstruction(match,Rules.busyUntil(captured,provisional,match.seconds()));
            notes.add(target+" "+from+"→"+(from+1)+" 已开工，"+Rules.duration(seconds));
            service.say(target+"已开工");
            buildingDone=true;next();return;
        }
        boolean research=findingArmory||findingPlant;
        if(observeWorker(d,research))return;
        if(!research&&page==0){
            initialBusy=busy;initialJobs.clear();
            for(Scene.Row r:d.rows())if(r.busy()){
                initialJobs.add(r.name());
                free=false;
            }
        }
        boolean repeated=!pages.add(scene.pageKey());
        boolean end=repeated||++page>=8;
        Map<String,Integer> observed=new HashMap<>();
        for(Scene.Row row:d.rows()){
            if(!Plan.BUILDINGS.contains(row.name())||row.level()<1||row.busy())continue;
            observed.merge(row.name(),row.level(),Math::min);
            if(!research&&!initialJobs.contains(row.name()))levels.merge(row.name(),row.level(),Math::min);
        }
        if(!research)observed.replaceAll((k,v)->levels.getOrDefault(k,v));
        plan.save(observed,Collections.emptyMap(),-1);
        if(research){
            for(Scene.Row row:d.rows())if(wanted.equals(row.name())&&!row.busy()&&row.level()>0){
                select(row);return;
            }
            if(!end){scroll(false);return;}
            notes.add("未找到"+wanted+"的入口");
            plan.p.edit().putLong("entry."+wanted,System.currentTimeMillis()).apply();
            if(findingPlant)plantDone=true;else armDone=true;
            next();return;
        }
        if(!free){
            for(Scene.Row row:d.rows())if(row.busy()){
                String detail=row.seconds()>0?" 正在升级":buildAt>0?" 沿用上次计时":" 时间未读清，稍后复查";
                notes.add(row.title()+detail);
            }
            if(busy==0)notes.add(buildAt>0?"工人状态未读清，沿用上次计时":"工人状态未确认，稍后复查");
            if(buildAt<=0)retryClock();
            buildingDone=true;next();return;
        }
        if(backToRow){
            for(Scene.Row row:d.rows())if(!row.busy()&&wanted.equals(row.name())&&row.level()==from){
                select(row);return;
            }
            if(end){notes.add("列表已变化，稍后核对"+wanted);buildingDone=true;next();}
            else scrollBack();
            return;
        }
        Map<String,Priority.History> history=new LinkedHashMap<>();
        for(String key:buildings)history.put(key,plan.history(key));
        Set<String> excluded=new HashSet<>(skipped);
        excluded.addAll(initialJobs);
        Priority.Route route=Priority.route(buildings,d.rows(),levels,history,excluded,plan::limit,end,single);
        wanted=route.key();
        if(end&&repeated&&!levels.isEmpty()){
            // A temporary absence is not evidence of zero owned buildings.
            for(String key:buildings){
                if(key.equals(wanted))break;
                if(!levels.containsKey(key)&&history.get(key).knownBuilt()&&!excluded.contains(key)
                        &&history.get(key).omittedAge()>=900000)plan.omitted(key);
            }
        }
        switch(route.action()){
            case SELECT -> select(route.row());
            case MORE -> {
                service.say("查找"+Plan.display(wanted));
                scroll(false);
            }
            case BACK -> {
                backToRow=true;from=levels.get(wanted);pages.clear();pages.add(scene.pageKey());page=0;
                scrollBack();
            }
            case CARD -> {
                if(!free||ownBuildingBusy){notes.add("工人忙，暂不建造");buildingDone=true;next();return;}
                constructing=true;seek=0;offer=null;placement=null;
                sourceTabs.put(wanted,history.get(wanted).tab());
                service.say("核对"+Plan.display(wanted)+"是否可建");
                tap(990,89,Step.CLEAR,680);
            }
            case WAIT -> {
                buildingDone=true;notes.add("暂无可升级的已选建筑");next();
            }
        }
    }
    private void select(Scene.Row row){
        if(findingPlant||findingArmory){
            plan.p.edit().remove("entry."+wanted).apply();
            service.say("进入"+wanted);
        }else{
            from=row.level();target=row.name();
            service.say((single?"单项预演":"建筑第 "+plan.position(target)+" 项")+" · "+Plan.display(target));
        }
        tap(402,row.y(),Step.SELECT,1280);
    }
    private void scrollBack(){
        retry=0;turns++;
        service.gesture(513,262,491,640,970);
    }
    private boolean mayBuild(){
        return constructing&&!buildingDone&&free&&!ownBuildingBusy
                &&(single&&dry||startedOrder.equals(plan.ordered())&&plan.enabled(wanted))
                &&plan.limit(wanted)>=1&&Plan.BUILDINGS.contains(wanted)
                &&missing.contains(wanted)&&sourceTabs.containsKey(wanted)&&offer!=null
                &&wanted.equals(offer.name())&&offer.seconds()==seconds&&seconds>0;
    }
    private void skipNew(String reason){
        notes.add(wanted+"暂不建造，"+reason);
        skipped.add(wanted);next();
    }
    private boolean findTab(){
        int required=sourceTabs.getOrDefault(wanted,-1);
        if(required<0){fail("缺少建造分类");return false;}
        if(Catalog.tab(scene)==required)return true;
        if(++retry>3){fail("未找到建造分类");return false;}
        Scene.Point p=Catalog.tabButton(required);
        service.gesture(p.x(),p.y(),p.y(),60,890);return false;
    }
    private boolean seekMore(){
        // A reopened carousel may remember the last scroll position.
        if(seek>=4)return false;
        if(seek++<2)service.rewindCatalog();else service.slideCatalog();
        return true;
    }
    private void seekCard(Reader.Result d){
        if(!Catalog.menu(scene)){retry("未能重开建造菜单");return;}
        if(!findTab())return;
        if(!free||ownBuildingBusy){skipNew("工人忙");return;}
        String status=d.catalog().get(wanted);
        if(status!=null){
            plan.save(Collections.emptyMap(),d.catalog(),Catalog.tab(scene));
            if(!Priority.missing(status,levels.containsKey(wanted),initialJobs.contains(wanted))){
                skipNew(status);return;
            }
            missing.add(wanted);
        }
        if(d.offer()==null){
            if(status!=null){skipNew("普通资源或时长未确认");return;}
            if(offer!=null){skipNew("卡片已发生变化");return;}
            if(!seekMore())skipNew("未确认零座、普通资源和时长");
            return;
        }
        if(offer==null){
            offer=d.offer();seconds=offer.seconds();service.say("核对新建"+wanted+" · "+Rules.duration(seconds));
            service.read(490);return;
        }
        if(!offer.equals(d.offer())||!mayBuild()){skipNew("未通过二次核对");return;}
        Scene.Point p=offer.point();
        tap(p.x(),p.y(),Step.PLACE,1050);
    }
    private void place(){
        Placement current=Placement.find(scene);
        if(current==null){retry("没有确认绿色空地，未提交建造");return;}
        if(placement==null){placement=current;service.read(490);return;}
        if(!placement.matches(current)||!mayBuild()){fail("摆放状态有变，未提交建造");return;}
        placement=current;
        if(dry||service.pausing()){
            Scene.Point cancel=current.cancel();
            tap(cancel.x(),cancel.y(),Step.CANCEL_NEW,890);return;
        }
        checking=permit=true;seek=0;
        provisional=now()+seconds*1000;
        Scene.Point confirm=current.confirm();
        tap(confirm.x(),confirm.y(),Step.CHECK_NEW,2000);
    }
    private void checkNew(Reader.Result d){
        placement=null;
        if(!Catalog.menu(scene)){
            Scene.Point hammer=Catalog.hammer(scene);
            if(hammer==null||Placement.find(scene)!=null){retry("请核对新建筑是否开工");return;}
            if(++retry>2){fail("未能复核已建数量");return;}
            service.gesture(hammer.x(),hammer.y(),hammer.y(),60,980);return;
        }
        if(!findTab())return;
        if(!"已建造".equals(d.catalog().get(wanted))){
            if(!seekMore())fail("未确认"+wanted+"已建数量增加");
            return;
        }
        verified=buildingDone=true;checking=false;buildAt=provisional;
        recordConstruction(new Scene.Row(0,0,true,wanted),buildAt);
        plan.p.edit().putString("state."+wanted,"新建中").remove("entry."+wanted).remove("omitted."+wanted).apply();
        if("研究所".equals(wanted))armDone=true;
        if(PLANT.equals(wanted))plantDone=true;
        notes.add(wanted+"已开始建造 · "+Rules.duration(seconds));
        next();
    }
    private void remember(String key,long due){
        plan.p.edit().putLong(key,System.currentTimeMillis()+Math.max(0,due-now())).apply();
    }
    private void openArmory(Reader.Result d){
        if(Armory.grid(scene)){advance(Step.ARM_GRID);armGrid();return;}
        Scene.Point lens=Armory.magnifier(scene);
        if(lens==null){retry("未识别到研究所放大镜");return;}
        observedArmory=d.seconds();armCaptured=captured;
        tap(lens.x(),lens.y(),Step.ARM_GRID,900);
    }
    private void armGrid(){
        if(!Armory.grid(scene)){retry("未读到研究所列表");return;}
        if(Armory.busy(scene)){
            armDone=true;armAt=Rules.busyUntil(armCaptured,armAt,observedArmory);
            if(armAt==0)retryClock();
            if(observedArmory>0)remember("armory",armAt);
            notes.add(armAt>0?"研究所忙":"研究所忙，时间未读清");
            next();return;
        }
        List<Scene.Point> icons=Armory.icons(scene);
        if(armIndex>=icons.size()){
            int key=icons.hashCode();
            if(armScrolls>=2||key==previousGrid){
                notes.add("研究所未找到可用的"+armTarget);armDone=true;next();return;
            }
            armScrolls++;previousGrid=key;armIndex=0;
            service.gesture(513,453,186,630,850);return;
        }
        Scene.Point p=icons.get(armIndex++);
        tap(p.x(),p.y(),Step.ARM_INFO,620);
    }
    private void armInfo(Reader.Result d){
        if(!scene.info()){retry("研究项目信息页未确认");return;}
        int current=scene.currentLevel();
        if(Plan.ARMORY.contains(d.name())&&current>0&&current<=30)
            plan.p.edit().putInt("at."+d.name(),current).apply();
        if(!armTarget.equals(d.name())){tap(979,106,Step.ARM_GRID,610);return;}
        if(current>0&&current>=plan.limit(armTarget)){
            notes.add(armTarget+"已达上限");armSkipped.add(armTarget);next();return;
        }
        target=armTarget;
        tap(860,119,Step.ARM_DETAIL,750);
    }
    private boolean recentlyMissing(String key){
        long age=System.currentTimeMillis()-plan.p.getLong("entry."+key,0);
        return age>=0&&age<900000;
    }
    private void next(){
        if(service.pausing()){service.finishVisit(result(),deadline(1800000));return;}
        stable=0;findingPlant=false;findingArmory=false;constructing=false;offer=null;placement=null;seek=0;
        if(!buildingDone&&buildings.stream().anyMatch(k->!skipped.contains(k))){
            advance(Step.CLEAR);service.read(320);return;
        }
        buildingDone=true;
        for(String key:startedOrder){
            if(!plantDone&&tryResearch&&key.equals(Plan.TROOPS[troop])){
                if(plan.history(PLANT).unavailable()||recentlyMissing(PLANT)){
                    notes.add(PLANT+(recentlyMissing(PLANT)?"等待入口":plan.availability(PLANT)));plantDone=true;continue;
                }
                wanted=PLANT;findingPlant=true;
            }else if(!armDone&&Plan.ARMORY.contains(key)&&!armSkipped.contains(key)
                    &&plan.p.getInt("at."+key,0)<plan.limit(key)){
                if(!hasArmLink&&lists>0&&"未建造".equals(plan.availability("研究所"))
                        &&plan.deferEntryScan("研究所")){
                    notes.add("研究所未建造");armDone=true;continue;
                }
                if(!hasArmLink&&(plan.history("研究所").unavailable()||recentlyMissing("研究所"))){
                    notes.add("研究所"+(recentlyMissing("研究所")?"等待入口":plan.availability("研究所")));armDone=true;continue;
                }
                wanted="研究所";findingArmory=true;armTarget=key;
                armIndex=armScrolls=previousGrid=0;
            }else continue;
            service.say(Plan.QUEUES[Plan.queue(key)]+"第 "+plan.position(key)+" 项 · "+Plan.display(key));
            if(scene.list()){
                for(Scene.Row row:visibleRows)if(!row.busy()&&row.level()>0&&row.name().equals(wanted)){
                    select(row);return;
                }
            }
            advance(Step.CLEAR);service.read(320);return;
        }
        exit();
    }
    private void skipBuilding(){
        notes.add(target+"未确认可用普通资源升级");
        skipped.add(target);
        buildingDone=true;retryAt=now()+300000;next();
    }
    private void detail(Reader.Result d,boolean lab){
        if(!scene.detail()){retry("无法读取升级详情");return;}
        int to=scene.digit(815,155,43,33,Scene.GREEN);
        if(lab)from=scene.currentLevel();
        if(lab&&!findingArmory&&troop==12&&!scene.flameTitle()){retry("请核对战车图标");return;}
        if(!(lab&&!findingArmory?Plan.title(troop):target).equals(d.name())||to!=from+1||from<1){
            retry("名称或等级不一致");return;
        }
        if(lab)plan.p.edit().putInt("at."+target,from).apply();
        if(!plan.allowed(target,from)&&!(single&&dry&&startedOrder.contains(target)&&from<plan.limit(target))){
            notes.add(target+"已达上限或未选");
            if(findingArmory)armSkipped.add(target);
            else if(lab){troop=plan.troop();plantDone=troop<0;}
            else skipped.add(target);
            next();return;
        }
        if(!Rules.permitted(from,d.seconds(),d.action())||!(findingArmory?Armory.confirm(scene,from):lab?scene.researchConfirm(from):scene.confirm(from))){
            if(!checking&&retry>=2){
                if(!lab){skipBuilding();return;}
                notes.add(target+"暂不能使用普通资源研究");
                if(findingArmory)armSkipped.add(target);else plantDone=true;
                next();return;
            }
            retry((lab?"研究":"普通升级")+"条件未通过 "+(d.seconds()==0?"未识别时长":!"升级".equals(d.action())?"未识别按钮":"请核对资源"));return;
        }
        if(stable==0){previousLevel=from;seconds=d.seconds();stable=1;service.read(510);return;}
        if(seconds!=d.seconds()||from!=previousLevel){fail("两次读到的时间不一致");return;}
        String action=target+" "+from+"→"+to+" · "+Rules.duration(seconds);
        service.say(action);
        if(dry){
            if(scene.upgradeButton()==null){fail("没有识别到普通升级按钮");return;}
            notes.add(action);
            if(findingArmory)armDone=true;else if(lab)plantDone=true;else buildingDone=true;
            next();
            return;
        }
        long wait=seconds*1000;
        Scene.Point button=scene.upgradeButton();
        if(button==null){fail("没有识别到普通升级按钮");return;}
        provisional=now()+wait;
        if(!lab)checking=true;
        permit=true;tap(button.x(),button.y(),findingArmory?Step.ARM_VERIFY:lab?Step.AFTER_RESEARCH:Step.VERIFY,2300);
    }
}
