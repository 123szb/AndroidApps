package cn.yaojing.app;

// Integrate device motion before rounding to desktop pixels. Never correct
// towards the Android cursor: it stops at the edge before a slow cursor does.
final class MouseAxis {
    private double position=Double.NaN;
    void reset(){position=Double.NaN;}
    void start(float p){position=p;}
    float advance(float delta,float min,float max,int percent){
        if(Double.isNaN(position))position=(min+max)/2;
        // A slow mouse count on the Y700 moves the native cursor about 2 px.
        position=Math.max(min,Math.min(max,position+delta*2.0*percent/100.0));
        return (float)position;
    }
}
