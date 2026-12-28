package cn.daojiang.app;

import java.util.Arrays;

public final class Checks {
    private static int checks;
    private static void require(boolean ok){
        checks++;
        if(!ok)throw new AssertionError("case "+checks);
    }
    private static void fill(int[] data,int x,int y,int width,int height,int rgb){
        for(int i=0;i<height;i++)Arrays.fill(data,(y+i)*Scene.W+x,(y+i)*Scene.W+x+width,rgb);
    }
    public static void main(String[] args){
        require(Rules.seconds("15分")==900);
        require(Rules.seconds("3小时")==10800);
        require(Rules.seconds("1小时 8分 9秒")==4089);
        require(Rules.seconds("1天2小时3分钟")==93780);
        require(Rules.seconds("钻石 22")==0);
        require(Rules.seconds("未知")==0);
        require(Rules.seconds("12")==0);
        require(Rules.permitted(1,900,"升级"));
        require(!Rules.permitted(1,900,"立刻完成"));
        require(!Rules.permitted(1,900,"立即完成"));
        require(!Rules.permitted(1,900,"升级 22"));
        require(!Rules.permitted(0,900,"升级"));
        require(!Rules.permitted(1,0,"升级"));
        require(Rules.freeWorker("您有一位空闲的建筑工人。"));
        require(Rules.freeWorker("建筑工人空闲"));
        require(!Rules.freeWorker("没有空闲的建筑工人"));
        require(!Rules.freeWorker("暂无建筑工人空闲"));
        require(!Rules.freeWorker("有0位空闲的建筑工人"));
        require(Rules.nextCheck(50000,65000,95000,300000)==65000);
        require(Rules.nextCheck(50000,49000,95000,300000)==62000);
        require(Rules.nextCheck(50000,0,0,300000)==350000);
        require(Rules.nextCheck(50000,0,95000,300000)==95000);
        require(Rules.viewport(2688,1216));
        require(!Rules.viewport(1216,2688));
        require(Rules.viewport(1920,1080));
        require(Rules.viewport(2560,1600));
        require(!Rules.viewport(1024,600));
        require(Math.abs(Scene.screenX(292,2560,1600)-295)<2);
        require(Math.abs(Scene.screenX(660,2560,1600)-1280)<2);
        int[] data=new int[Scene.W*Scene.H];
        Scene s=new Scene(data);
        require(!s.home()&&!s.grid()&&!s.list()&&!s.confirm(1)&&!s.researchConfirm(6));
        fill(data,0,0,Scene.W,Scene.H,0x6ea12c);
        fill(data,10,91,40,70,0x63bdea);
        fill(data,30,530,40,30,0x73c7ef);
        data[121*Scene.W+110]=0xfcaa83;
        data[149*Scene.W+107]=0xec946b;
        data[109*Scene.W+82]=data[153*Scene.W+82]=data[108*Scene.W+129]=0xd8d8cf;
        data[125*Scene.W+102]=0x502708;
        data[136*Scene.W+97]=0xb3785c;
        fill(data,1200,36,20,20,0xfd55f1);
        fill(data,1249,520,30,30,0xffb311);
        s=new Scene(data);
        require(new Scene.Point(109,131).equals(s.assistant())&&s.drops().isEmpty());
        fill(data,501,301,27,25,0xffffff);
        fill(data,506,305,16,16,0xfdd111);
        require(s.drops().size()==1);
        fill(data,450,261,142,143,0x36d0ce);
        fill(data,501,301,27,25,0xffffff);
        fill(data,506,305,16,16,0xfdd111);
        require(s.drops().isEmpty());
        fill(data,800,402,89,26,0xffffff);
        fill(data,806,407,17,16,0xfdd111);
        fill(data,828,407,17,16,0xc37738);
        require(s.drops().isEmpty());
        int[] tablet=new int[data.length];
        for(int y=0;y<Scene.H;y++){
            if(y>490)System.arraycopy(data,y*Scene.W,tablet,y*Scene.W+182,110);
            if(y<Scene.H-36)System.arraycopy(data,y*Scene.W,tablet,(y+36)*Scene.W+183,150);
            System.arraycopy(data,y*Scene.W+1154,tablet,y*Scene.W+972,166);
        }
        Scene tab=new Scene(tablet,182);
        require(new Scene.Point(292,167).equals(tab.assistant()));
        require(!new Scene(new int[tablet.length],182).home());
        Arrays.fill(data,0);
        fill(data,384,98,490,15,0x387488);
        fill(data,634,94,35,15,0xffffff);
        fill(data,380,158,577,235,0xf1e5c1);
        fill(data,712,434,128,42,0xa8e050);
        require(new Scene(data).enterGame()==null);
        fill(data,475,436,129,40,0xfb7538);
        require(new Scene.Point(775,454).equals(new Scene(data).enterGame()));
        // International home HUD omits the left rail. Its advisor is close to the edge.
        Arrays.fill(data,0);
        fill(data,30,530,40,30,0x73c7ef);
        fill(data,1200,36,20,20,0xfd55f1);
        fill(data,1249,520,30,30,0xffb311);
        data[98*Scene.W+42]=0xfcaa83;
        data[126*Scene.W+39]=0xec946b;
        data[86*Scene.W+14]=data[130*Scene.W+14]=data[85*Scene.W+61]=0xd8d8cf;
        data[102*Scene.W+34]=0x502708;
        data[113*Scene.W+29]=0xb3785c;
        require(!new Scene(data).home());
        fill(data,1270,84,42,60,0x63bdea);
        require(new Scene.Point(41,108).equals(new Scene(data).assistant()));
        fill(data,943,125,43,390,0xebddb8);
        data[99*Scene.W+977]=0x387388;
        data[88*Scene.W+898]=0x38768b;
        data[125*Scene.W+319]=0xe7d6b0;
        data[99*Scene.W+590]=0xf1e1ba;
        data[100*Scene.W+552]=0x3594af;
        require(new Scene(data).list()&&!new Scene(data).advisor());
        java.util.List<String> old=Arrays.asList("迫击炮","加农炮","狙击塔","司令部");
        java.util.List<String> order=Priority.restore("狙击塔\n迫击炮\n狙击塔\n已移除",old);
        require(order.equals(Arrays.asList("狙击塔","迫击炮","加农炮","司令部")));
        require(Priority.restore("",old).equals(old));
        java.util.List<Scene.Row> rows=Arrays.asList(new Scene.Row(140,1,false,"迫击炮"),
            new Scene.Row(150,2,false,"加农炮"),new Scene.Row(220,6,false,"狙击塔"),
            new Scene.Row(310,3,false,"狙击塔"),new Scene.Row(400,1,true,"狙击塔"));
        java.util.Set<String> skipped=new java.util.HashSet<>();
        require(Priority.first(order,rows,skipped,k->10).y()==310);
        require(Priority.first(order,rows,skipped,k->k.equals("狙击塔")?3:10).y()==140);
        order=Priority.change(order,"狙击塔",false);
        require(order.get(0).equals("迫击炮")&&order.size()==3);
        order=Priority.change(order,"狙击塔",true);
        require(order.get(3).equals("狙击塔"));
        require(Priority.change(order,"狙击塔",true).equals(order));
        skipped.add("迫击炮");
        require(Priority.first(order,rows,skipped,k->10).name().equals("加农炮"));
        require(Priority.first(order,rows,skipped,k->1)==null);
        require(Priority.first(Arrays.asList("司令部","狙击塔"),rows,skipped,k->10).name().equals("狙击塔"));
        System.out.println(checks+" checks passed");
    }
}
