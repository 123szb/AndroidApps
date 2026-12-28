package cn.daojiang.app;

import static cn.daojiang.app.Scene.*;

/** Only the adjacent cross and check above a valid new-building footprint. */
record Placement(Point cancel, Point confirm) {
    private static final Test ORANGE=c->r(c)>190&&g(c)>60&&g(c)<133&&b(c)<55&&r(c)-g(c)>88;
    private static final Test TILE=c->g(c)>222&&g(c)-r(c)>72&&g(c)-b(c)>65&&Math.abs(r(c)-b(c))<32;
    private static final Test BORDER=c->r(c)<88&&g(c)>88&&g(c)<150&&b(c)>125&&b(c)-r(c)>65;
    static boolean ordinaryCard(Scene s,int x){
        // Full blue frame and ordinary white resource price, without a red
        // shortage, a gem or the grey lock/limit message of a disabled card.
        return x>=100&&x<=W-100&&s.count(x-75,537,150,3,BORDER)>300
                &&s.count(x-99,380,7,121,BORDER)>315&&s.count(x+92,380,7,121,BORDER)>315
                &&s.count(x-83,430,166,77,WHITE)>55&&s.count(x-83,430,166,77,WOOD)>38
                &&s.count(x-83,430,166,77,PINK)==0
                &&s.count(x-83,430,166,77,c->r(c)>181&&g(c)<110&&b(c)<100)<5;
    }
    static Placement find(Scene s){
        if(!s.home())return null;
        Placement found=null;
        for(int y=105;y<=422;y++)for(int x=300;x<=970;x++){
            if(!WHITE.check(s.at(x,y))||!ORANGE.check(s.at(x-14,y))||!ORANGE.check(s.at(x+14,y))
                    ||!ORANGE.check(s.at(x,y-14))||!ORANGE.check(s.at(x,y+14))
                    ||!LIME.check(s.at(x+51,y-14))||!LIME.check(s.at(x+67,y)))continue;
            if(s.count(x-19,y-18,38,36,ORANGE)<810||s.count(x+32,y-18,38,36,LIME)<810
                    ||s.count(x-4,y-4,9,9,WHITE)<40||s.count(x+37,y-11,29,23,WHITE)<95)continue;
            // Opposite strokes of the cross and the ascending white tick.
            if(s.count(x-8,y-8,6,6,WHITE)<13||s.count(x+3,y-8,6,6,WHITE)<13
                    ||s.count(x-8,y+3,6,6,WHITE)<13||s.count(x+3,y+3,6,6,WHITE)<13
                    ||s.count(x+54,y-10,9,9,WHITE)<24||s.count(x+44,y+2,9,9,WHITE)<24)continue;
            int green=s.count(x-35,y+30,122,93,TILE);
            if(green<145||s.count(x-35,y+30,60,93,TILE)<30||s.count(x+26,y+30,61,93,TILE)<30)continue;
            if(found!=null&&(Math.abs(found.cancel.x()-x)>6||Math.abs(found.cancel.y()-y)>6))return null;
            if(found==null)found=new Placement(new Point(x,y),new Point(x+51,y));
        }
        return found;
    }
    boolean matches(Placement other){
        return other!=null&&Math.abs(cancel.x()-other.cancel.x())<=3&&Math.abs(cancel.y()-other.cancel.y())<=3;
    }
    boolean allows(Point point,boolean preview,boolean approved){
        return preview?cancel.equals(point):approved&&confirm.equals(point);
    }
}
