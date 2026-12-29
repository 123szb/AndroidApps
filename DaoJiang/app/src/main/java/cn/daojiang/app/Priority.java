package cn.daojiang.app;

import java.util.*;
import java.util.function.ToIntFunction;

/** The displayed order and the execution order use the same stable item keys. */
final class Priority {
    static List<String> restore(String saved,Collection<String> enabled){
        LinkedHashSet<String> result=new LinkedHashSet<>();
        for(String key:saved.split("\n"))if(enabled.contains(key))result.add(key);
        result.addAll(enabled);
        return new ArrayList<>(result);
    }
    static List<String> change(List<String> order,String key,boolean selected){
        List<String> changed=new ArrayList<>(order);
        if(!selected)changed.remove(key);
        else if(!changed.contains(key))changed.add(key);
        return changed;
    }
    static int position(List<String> order,String name,ToIntFunction<String> queue){
        int number=0,group=queue.applyAsInt(name);
        for(String key:order){
            if(queue.applyAsInt(key)==group)number++;
            if(key.equals(name))return number;
        }
        return 0;
    }
    static boolean missing(String state,boolean knownLevel,boolean busy){
        return "未建造".equals(state)&&!knownLevel&&!busy;
    }
    enum Action { SELECT, MORE, BACK, CARD, WAIT }
    record Route(Action action,String key,Scene.Row row){}
    record History(int level,String state,long age,long omittedAge,int tab){
        boolean fresh(long duration){return age>=0&&age<duration;}
        boolean locked(){return state.startsWith("未解锁")&&fresh(6*3600000L);}
        boolean unavailable(){return locked()||state.equals("未建造")&&fresh(1800000);}
        boolean knownBuilt(){return level>0||state.startsWith("已建造")||state.equals("新建中");}
    }
    /** Cached observations only decide where to look. SELECT always carries a
     * live row. BACK has no stored coordinates and CARD requires a fresh 0/N. */
    static Route route(List<String> keys,List<Scene.Row> visible,Map<String,Integer> levels,
                       Map<String,History> history,Set<String> skipped,ToIntFunction<String> limit,
                       boolean complete,boolean force){
        for(String key:keys){
            if(skipped.contains(key))continue;
            History h=history.get(key);
            Scene.Row row=first(Collections.singletonList(key),visible,skipped,limit);
            int cap=limit.applyAsInt(key);
            int seen=levels.getOrDefault(key,0);
            if(row!=null&&(seen==0||row.level()<=seen))return new Route(Action.SELECT,key,row);
            if(seen>0&&seen<cap)return new Route(Action.BACK,key,null);
            if(seen>0&&seen>=cap)continue;
            if(!force&&(h.locked()||h.fresh(1800000)&&h.level()>=cap
                    ||h.omittedAge()>=0&&h.omittedAge()<900000))continue;
            if(h.tab()>=0&&!h.knownBuilt()&&(complete||h.state().equals("未建造")))
                return new Route(Action.CARD,key,null);
            if(!complete)return new Route(Action.MORE,key,null);
        }
        return new Route(Action.WAIT,"",null);
    }
    // Level zero is not accepted from a row. Only a live, unlocked 0/N card
    // may supply a construction candidate, and it shares the worker slot.
    static Scene.Row job(List<String> order,List<Scene.Row> rows,Set<String> missing,Set<String> skipped,ToIntFunction<String> limit){
        Scene.Row upgrade=first(order,rows,skipped,limit);
        for(String key:order){
            if(upgrade!=null&&upgrade.name().equals(key))return upgrade;
            if(missing.contains(key)&&!skipped.contains(key)&&limit.applyAsInt(key)>=1)
                return new Scene.Row(0,0,false,key);
        }
        return null;
    }
    static Scene.Row first(List<String> order,List<Scene.Row> rows,Set<String> skipped,ToIntFunction<String> limit){
        for(String key:order){
            if(skipped.contains(key))continue;
            Scene.Row best=null;
            for(Scene.Row row:rows){
                if(row.busy()||!row.name().equals(key)||row.level()<1||row.level()>=limit.applyAsInt(key))continue;
                if(best==null||row.level()<best.level())best=row;
            }
            if(best!=null)return best;
        }
        return null;
    }
}
