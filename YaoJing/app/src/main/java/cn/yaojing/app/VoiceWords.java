package cn.yaojing.app;

import java.util.LinkedHashMap;

final class VoiceWords {
    static final String DEFAULTS="遥镜=遥境\n姚镜=遥境\n真率=帧率\n针率=帧率";

    static boolean valid(String rules){
        for(String line:rules.split("\n")){
            if(line.trim().isEmpty())continue;
            String[] pair=line.split("=",-1);
            if(pair.length!=2)return false;
            for(String side:pair)if(side.trim().isEmpty()||side.length()>32)return false;
        }
        return true;
    }
    // Longest matching term wins. Never process replacement output a second time.
    static String correct(String input,String rules){
        if(rules.isEmpty()||!valid(rules))return input;
        LinkedHashMap<String,String> terms=new LinkedHashMap<>();
        for(String line:rules.split("\n")){
            if(line.trim().isEmpty())continue;
            String[] pair=line.split("=",-1);
            terms.put(pair[0].trim(),pair[1].trim());
        }
        StringBuilder result=new StringBuilder();
        for(int i=0;i<input.length();){
            String match="";
            for(String term:terms.keySet()){
                if(term.length()>match.length()&&input.startsWith(term,i))match=term;
            }
            if(match.isEmpty())result.append(input.charAt(i++));
            else{result.append(terms.get(match));i+=match.length();}
        }
        return result.toString();
    }
}
