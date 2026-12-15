public final class OemFuelWindow308SelfTest {
    static int tests;
    static void ok(boolean b,String m){tests++;if(!b)throw new AssertionError(m);}
    public static void main(String[]args){
        // 0..20km, 8L/100 = 1.6L; model=2.0L -> factor .8
        OemFuelWindow308.Result r=OemFuelWindow308.evaluate(0,8,20,8,20,2.0,true);
        ok(r.accepted,"valid window");
        ok(Math.abs(r.factor-0.8)<0.000001,"factor");
        ok(Math.abs(r.oemLiters-1.6)<.000001,"oem liters");
        ok(!OemFuelWindow308.evaluate(0,8,4,8,4,.4,true).accepted,"short ignored");
        ok(!OemFuelWindow308.evaluate(20,8,0,8,0,2,true).accepted,"reset detected");
        ok(!OemFuelWindow308.evaluate(0,8,20,8,40,2,true).accepted,"distance invalid");
        ok(!OemFuelWindow308.evaluate(0,8,20,8,20,2,false).accepted,"stale");
        ok(!OemFuelWindow308.evaluate(0,8,20,8,20,0,true).accepted,"div zero blocked");
        ok(!OemFuelWindow308.evaluate(900,8,906,8,6,.48,true).accepted,"large accumulator rounding");
        ok(!OemFuelWindow308.evaluate(0,8,20,8,20,10,true).accepted,"outlier candidate");
        ok(!OemFuelWindow308.evaluate(Double.NaN,8,20,8,20,2,true).accepted,"nan");
        System.out.println("OemFuelWindow308: PASS "+tests+" assertions");
    }
}
