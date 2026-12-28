package cn.daojiang.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

final class Plan {
    static final String[] PRIORITY={"迫击炮","加农炮","狙击塔","火焰喷射器"};
    static final String[][] GROUPS={
        {"防御建筑","迫击炮","加农炮","狙击塔","火焰喷射器","重机枪","火箭发射器","巨型加农炮","小怪发射器","震爆火箭炮","地堡","驻防哨站"},
        {"生产建筑","民房","锯木厂","采石场","铁矿厂"},
        {"储存建筑","木材库","石材库","钢材库","金库","保险库"},
        {"进攻与支援","登陆艇","战舰","研究所","原型部队工厂","武器实验室","雕像建造所","神像仓库","雕刻工坊"},
        {"基地与探索","司令部","雷达","潜水艇"}
    };
    static final String[] TROOPS={"弹雨战车","小怪加农炮2型","激光坦克2型","重型直升机","克隆步兵","极冻坦克",
            "营养医师","极冻炮手","震爆突击兵","守护者","工程师 · 第3排","西瓜炮手","超级烈焰战车","工程师 · 第4排","震爆投弹兵"};
    static String title(int index){return TROOPS[index].split(" · ")[0];}
    int troop(){
        if(enabled(TROOPS[12])&&p.getInt("at."+TROOPS[12],0)<limit(TROOPS[12]))return 12;
        for(int i=0;i<TROOPS.length;i++)if(enabled(TROOPS[i])&&p.getInt("at."+TROOPS[i],0)<limit(TROOPS[i]))return i;
        return -1;
    }
    static final Set<String> KNOWN=new LinkedHashSet<>();
    static{KNOWN.addAll(Arrays.asList(TROOPS));for(String[] group:GROUPS)KNOWN.addAll(Arrays.asList(group).subList(1,group.length));}
    final SharedPreferences p;
    Plan(Context c){p=c.getSharedPreferences("plan",0);}
    boolean primary(String name){return Arrays.asList(PRIORITY).contains(name);}
    boolean enabled(String name){return KNOWN.contains(name)&&p.getBoolean("on."+name,primary(name));}
    int limit(String name){return p.getInt("to."+name,10);}
    boolean allowed(String name,int level){return enabled(name)&&level>0&&level<limit(name);}
    int rank(String name,int level){return (primary(name)?0:10000)+level*100+new ArrayList<>(KNOWN).indexOf(name);}
    int selected(){int n=0;for(String name:KNOWN)if(enabled(name))n++;return n;}
    void save(Map<String,Integer> levels){
        if(levels.isEmpty())return;
        SharedPreferences.Editor e=p.edit();
        for(String name:KNOWN)if(!Arrays.asList(TROOPS).contains(name))if(levels.containsKey(name))e.putInt("at."+name,levels.get(name));else e.remove("at."+name);
        e.putLong("seen",System.currentTimeMillis()).apply();
    }
}
