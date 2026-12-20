package cn.yaojing.app;

// Apply gain locally, then send an absolute coordinate. Android retains its
// system pointer speed and the Windows host never accelerates this movement.
final class MouseAxis {
    private float last=Float.NaN,position;
    void reset(){last=Float.NaN;}
    float map(float raw,float min,float max,int percent){
        float p=Math.max(min,Math.min(max,raw));
        if(Float.isNaN(last)||percent==100)position=p;
        else {
            position+=(p-last)*percent/100f;
            // Without pointer capture the system pointer stops at each edge.
            // Taper the offset there so every corner remains reachable.
            float limit=Math.min((max-min)*.15f,Math.min(p-min,max-p)*.75f);
            position=Math.max(p-limit,Math.min(p+limit,position));
        }
        last=p;
        return position;
    }
}
