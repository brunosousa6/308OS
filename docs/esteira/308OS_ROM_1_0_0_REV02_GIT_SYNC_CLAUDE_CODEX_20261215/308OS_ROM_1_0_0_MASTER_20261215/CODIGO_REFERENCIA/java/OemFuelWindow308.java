/**
 * Pure Trip A differential estimate, matching documented TripRaiseDelta assumptions.
 * This is a candidate calibration factor to compare WITH fill-ups, not direct fuel measurement.
 */
public final class OemFuelWindow308 {
    public static final class Result {
        public final boolean accepted;
        public final String why;
        public final double deltaKm, oemLiters, modelLiters, factor, roundingErrorLiters;
        Result(boolean ok,String why,double d,double liters,double model,double factor,double err) {
            this.accepted=ok; this.why=why; this.deltaKm=d; this.oemLiters=liters;
            this.modelLiters=model; this.factor=factor; this.roundingErrorLiters=err;
        }
    }
    private OemFuelWindow308() { }
    public static Result evaluate(double tripStartKm, double l100Start, double tripEndKm, double l100End,
                                  double ownDeltaKm, double modelBaseLiters, boolean fresh) {
        if (!fresh) return reject("stale");
        if (!finite(tripStartKm) || !finite(tripEndKm) || !finite(l100Start) || !finite(l100End)
                || !finite(ownDeltaKm) || !finite(modelBaseLiters)) return reject("nonfinite");
        if (tripStartKm < 0 || tripEndKm < 0 || l100Start <= 0 || l100End <= 0 || ownDeltaKm < 0 || modelBaseLiters <= 0)
            return reject("invalid_input");
        double dKm = tripEndKm - tripStartKm;
        if (dKm < 0) return reject("reset_detected");
        if (dKm < 5.0) return reject("short_window");
        double deltaTolerance = 1.5 + .03 * Math.max(0,ownDeltaKm);
        if (Math.abs(dKm-ownDeltaKm) > deltaTolerance) return reject("distance_mismatch");
        double oem = tripEndKm * l100End / 100.0 - tripStartKm * l100Start / 100.0;
        if (oem <= 0) return reject("nonpositive_oem");
        double error = (tripStartKm+tripEndKm)*0.05/100.0 + 2 * .5 * Math.max(l100Start,l100End)/100.0;
        if (error > Math.max(.1, .2*oem)) return reject("rounding_uncertainty");
        double factor = oem/modelBaseLiters;
        if (factor < .5 || factor > 1.8) return reject("factor_outlier");
        return new Result(true,"valid_oem_delta",dKm,oem,modelBaseLiters,factor,error);
    }
    private static boolean finite(double d) { return Double.isFinite(d); }
    private static Result reject(String why) { return new Result(false,why,0,0,0,Double.NaN,0); }
}
