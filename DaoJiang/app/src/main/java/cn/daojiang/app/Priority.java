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
