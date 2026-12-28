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
