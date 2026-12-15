public final class SmartVolumePolicy308SelfTest {
    static int tests;
    static void ok(boolean b,String m){tests++;if(!b)throw new AssertionError(m);}
    static int t(SmartVolumePolicy308.Mode m,double v,int cur){return SmartVolumePolicy308.target(m,SmartVolumePolicy308.Source.AA,v,true,false,false,cur);}
    public static void main(String[]args){
        ok(t(SmartVolumePolicy308.Mode.OFF,100,0)==0,"off");
        ok(t(SmartVolumePolicy308.Mode.LOW,0,0)==0,"zero");
        ok(t(SmartVolumePolicy308.Mode.LOW,61,0)==2,"low 60");
        ok(t(SmartVolumePolicy308.Mode.HIGH,100,0)==5,"cap high");
        ok(t(SmartVolumePolicy308.Mode.LOW,29,1)==1,"hysteresis");
        ok(t(SmartVolumePolicy308.Mode.LOW,23,1)==0,"below hysteresis");
        ok(SmartVolumePolicy308.target(SmartVolumePolicy308.Mode.LOW,SmartVolumePolicy308.Source.AA,null,false,false,false,2)==2,"no speed hold");
        ok(SmartVolumePolicy308.target(SmartVolumePolicy308.Mode.HIGH,SmartVolumePolicy308.Source.CALL,120.,true,false,true,3)==0,"call off");
        ok(SmartVolumePolicy308.target(SmartVolumePolicy308.Mode.HIGH,SmartVolumePolicy308.Source.AA,120.,true,true,false,3)==0,"reverse off");
        ok(SmartVolumePolicy308.nextStep(1,5,3000,-1)==2,"one step");
        ok(SmartVolumePolicy308.nextStep(2,5,3900,3000)==2,"rate limited");
        ok(SmartVolumePolicy308.nextStep(2,0,6500,3000)==1,"decrease one step");
        System.out.println("SmartVolumePolicy308: PASS "+tests+" assertions");
    }
}
