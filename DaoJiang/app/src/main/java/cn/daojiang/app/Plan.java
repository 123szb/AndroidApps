package cn.daojiang.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

final class Plan {
    static final String[] DEFAULTS={"迫击炮","加农炮","狙击塔","火焰喷射器"};
    static final String[][] GROUPS={
        {"防御建筑","迫击炮","加农炮","狙击塔","火焰喷射器","重机枪","火箭发射器","巨型加农炮","小怪发射器","震爆火箭炮","地堡","驻防哨站"},
        {"生产建筑","民房","锯木厂","采石场","铁矿厂"},
        {"储存建筑","木材库","石材库","钢材库","金库","保险库"},
        {"进攻与支援","登陆艇","战舰","研究所","原型部队工厂","武器实验室","神庙","雕像建造所","神像仓库","雕刻工坊"},
        {"基地与探索","司令部","雷达","潜水艇"}
    };
    static final String[] TROOPS={"弹雨战车","小怪加农炮2型","激光坦克2型","重型直升机","克隆步兵","极冻坦克",
            "营养医师","极冻炮手","震爆突击兵","守护者","工程师 · 第3排","西瓜炮手","超级烈焰战车","工程师 · 第4排","震爆投弹兵"};
    static final String[][] LAB_GROUPS={
        {"步兵类","步兵","重机枪手","火箭炮手","土著勇士","投弹兵","迫击炮手"},
        {"重装与空军","坦克","烈焰战车","机甲","火箭直升机"},
        {"特种部队","医师","激光突击兵","极冻先锋"},
        {"战舰武器","火炮","震爆弹","多管火箭炮"},
        {"战舰支援","引导弹","医药包","烟雾弹","机器小怪"},
        {"地雷","地雷","高爆地雷","震爆地雷"}
    };
    static final Set<String> BUILDINGS=new LinkedHashSet<>(),ARMORY=new LinkedHashSet<>(),KNOWN=new LinkedHashSet<>();
    static{
        for(String[] group:GROUPS)BUILDINGS.addAll(Arrays.asList(group).subList(1,group.length));
        for(String[] group:LAB_GROUPS)ARMORY.addAll(Arrays.asList(group).subList(1,group.length));
        KNOWN.addAll(BUILDINGS);KNOWN.add(TROOPS[12]);KNOWN.addAll(Arrays.asList(TROOPS));KNOWN.addAll(ARMORY);
    }
    // Keep the in-game name as the preference key so older plans still work.
    static String display(String name){return "司令部".equals(name)?"大本营（司令部）":name;}
    static String title(int index){return TROOPS[index].split(" · ")[0];}
    private static final String ORDER="order.v1";
    final SharedPreferences p;
    Plan(Context c){
        p=c.getSharedPreferences("plan",0);
        if(!p.contains(ORDER)){
            // Older versions only stored checkboxes. Migrate without losing limits.
            List<String> initial=new ArrayList<>();
            for(String key:KNOWN)if(p.getBoolean("on."+key,Arrays.asList(DEFAULTS).contains(key)))initial.add(key);
            p.edit().putString(ORDER,String.join("\n",initial)).apply();
        }
    }
    List<String> ordered(){
        String order=p.getString(ORDER,"");
        ArrayList<String> names=new ArrayList<>();
        for(String key:order.split("\n"))if(KNOWN.contains(key)&&!names.contains(key))names.add(key);
        return names;
    }
    static final String[] QUEUES={"岛上建筑","原型部队","研究所"};
    static int queue(String name){return BUILDINGS.contains(name)?0:ARMORY.contains(name)?2:1;}
    int position(String name){return Priority.position(ordered(),name,Plan::queue);}
    int selected(){return ordered().size();}
    String buildTitle(){return p.getString("build.title","建筑");}
    boolean matchesConstruction(Scene.Row row){
        return Rules.sameJob(p.getString("build.name",""),p.getInt("build.from",0),row.name(),row.level());
    }
    void construction(Scene.Row row,long finishWall){
        SharedPreferences.Editor edit=p.edit();
        if(row==null){
            edit.remove("build").remove("build.name").remove("build.title").remove("build.from").apply();
            return;
        }
        edit.putString("build.title",row.title()).putString("build.name",row.name()).putInt("build.from",row.level());
        if(finishWall>0)edit.putLong("build",finishWall);else edit.remove("build");
        // The headquarters is unique. Other types may have a lower, idle copy.
        if("司令部".equals(row.name())&&row.level()>0){
            edit.putInt("at.司令部",row.level()).putLong("read.司令部",System.currentTimeMillis())
                    .remove("state.司令部").remove("omitted.司令部");
        }
        if("司令部".equals(row.name())&&finishWall>0)edit.putLong("hq.changed",finishWall);
        edit.apply();
    }
    String constructionLabel(String name){
        if(!name.equals(p.getString("build.name","")))return "";
        long left=p.getLong("build",0)-System.currentTimeMillis();
        if(left<=0)return "";
        int from=p.getInt("build.from",0);
        return (from>0?from+"→"+(from+1)+" 级":"施工中")+" · "+Rules.duration((left+999)/1000);
    }
    int transparency(){return p.getInt("barTransparency",Rules.DEFAULT_TRANSPARENCY);}
    void setTransparency(int percent){p.edit().putInt("barTransparency",percent).apply();}
    boolean enabled(String name){return position(name)>0;}
    void setEnabled(String name,boolean on){
        if(!KNOWN.contains(name))return;
        List<String> order=Priority.change(ordered(),name,on);
        p.edit().putBoolean("on."+name,on).putString(ORDER,String.join("\n",order))
                .remove("omitted."+name).remove("entry."+name).apply();
    }
    int limit(String name){return p.getInt("to."+name,10);}
    boolean allowed(String name,int level){return enabled(name)&&level>0&&level<limit(name);}
    int troop(){
        for(String name:ordered()){
            int index=Arrays.asList(TROOPS).indexOf(name);
            if(index>=0&&p.getInt("at."+name,0)<limit(name))return index;
        }
        return -1;
    }
    String availability(String name){
        if(ARMORY.contains(name)){
            String state=p.getString("state.研究所","");
            if(unavailable(state))return "研究所"+state;
        }else if(Arrays.asList(TROOPS).contains(name)){
            String state=p.getString("state.原型部队工厂","");
            if(unavailable(state))return "原型部队工厂"+state;
        }
        return p.getString("state."+name,"");
    }
    static boolean unavailable(String state){
        return state.startsWith("未建造")||state.startsWith("未解锁");
    }
    private static int catalogTab(String name){
        if("司令部".equals(name)||"战舰".equals(name)||"雷达".equals(name)||"锯木厂".equals(name))return -1;
        for(int i=0;i<GROUPS.length;i++)if(Arrays.asList(GROUPS[i]).contains(name))
            return i==0?1:i<=2?0:2;
        return -1;
    }
    Priority.History history(String key){
        long time=System.currentTimeMillis();
        long seen=p.getLong("read."+key,0);
        long changed=p.getLong("hq.changed",0);
        if(time>=changed&&seen<changed)seen=0;
        return new Priority.History(p.getInt("at."+key,0),p.getString("state."+key,""),
                time-seen,time-p.getLong("omitted."+key,0),p.getInt("tab."+key,catalogTab(key)));
    }
    void omitted(String key){
        p.edit().putLong("omitted."+key,System.currentTimeMillis()).apply();
    }
    // When the advisor has no idle-research link and we last saw zero
    // buildings, allow periodic rediscovery after a manual construction.
    boolean deferEntryScan(String key){
        long now=System.currentTimeMillis(),last=p.getLong("probe."+key,0);
        if(last==0||last>now){p.edit().putLong("probe."+key,now).apply();return true;}
        if(now-last<3600000L)return true;
        p.edit().putLong("probe."+key,now).apply();return false;
    }
    void save(Map<String,Integer> levels,Map<String,String> catalog,int tab){
        if(levels.isEmpty()&&catalog.isEmpty())return;
        long time=System.currentTimeMillis();
        SharedPreferences.Editor e=p.edit();
        for(String name:BUILDINGS){
            if(!levels.containsKey(name)&&!catalog.containsKey(name))continue;
            e.putLong("read."+name,time).remove("omitted."+name);
            if(levels.containsKey(name)){
                if("司令部".equals(name)&&p.getInt("at."+name,0)!=levels.get(name))
                    e.putLong("hq.changed",time);
                e.putInt("at."+name,levels.get(name)).remove("state."+name);
            }else{
                String state=catalog.get(name);
                if(tab>=0)e.putInt("tab."+name,tab);
                if(unavailable(state))e.remove("at."+name);
                e.putString("state."+name,state.equals("已建造")?"已建造 · 暂无可升级项":state);
            }
        }
        e.putLong("seen",time).apply();
    }
}
