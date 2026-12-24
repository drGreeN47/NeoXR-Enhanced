package com.neoxr.player

/** Foreground observations only; never estimates from a single instantaneous current reading. */
class BatteryTrend {
    data class Sample(val time:Long,val percent:Double,val charge:Long?,val charging:Boolean)
    data class Estimate(val percentPerHour:Double?,val observedMs:Long,val samples:Int,val method:String) {
        fun remainingMs(percent:Double):Long?=percentPerHour?.takeIf{it>0}?.let{(percent.coerceIn(0.0,100.0)/it*3600000).toLong()}
    }
    private val samples=mutableListOf<Sample>()
    fun reset(){samples.clear()}
    fun add(sample:Sample) {
        if(!sample.percent.isFinite() || sample.percent !in 0.0..100.0)return
        val previous=samples.lastOrNull()
        if(previous!=null && sample.time<=previous.time)return
        if(previous!=null && (sample.time-previous.time>90000 || sample.charging!=previous.charging || sample.percent>previous.percent+0.5))reset()
        if(sample.charging)reset()
        samples.add(sample)
        while(samples.size>1 && sample.time-samples.first().time>600000)samples.removeAt(0)
    }
    private fun slope(points:List<Pair<Long,Double>>):Double? {
        if(points.size<4)return null
        val origin=points.first().first
        val values=points.map{(it.first-origin)/3600000.0 to it.second}
        val x=values.map{it.first}.average();val y=values.map{it.second}.average()
        val denominator=values.sumOf{(it.first-x)*(it.first-x)}
        if(denominator<=0)return null
        return values.sumOf{(it.first-x)*(it.second-y)}/denominator
    }
    fun estimate():Estimate {
        val first=samples.firstOrNull()?:return Estimate(null,0,0,"Collecting observations")
        val last=samples.last();val span=last.time-first.time
        fun result(rate:Double?,method:String)=Estimate(rate?.takeIf{it.isFinite() && it in 0.05..300.0},span,samples.size,method)
        if(last.charging)return result(null,"Charging")
        if(span<180000)return result(null,"Collecting observations")
        val charge=samples.filter{it.charge!=null && it.charge>0}
        if(charge.size>=4 && charge.last().time-charge.first().time>=180000 && charge.first().charge!!-charge.last().charge!!>=500 && last.percent>0 && last.charge!=null && last.charge>0) {
            val perHour=slope(charge.map{it.time to it.charge!!.toDouble()})?.let{-it}
            val capacity=last.charge/(last.percent/100.0)
            if(perHour!=null && perHour>0) {
                val estimate=result(perHour/capacity*100,"Observed charge counter")
                if(estimate.percentPerHour!=null)return estimate
            }
        }
        if(first.percent-last.percent>=2) {
            val rate=slope(samples.map{it.time to it.percent})?.let{-it}
            if(rate!=null && rate>0)return result(rate,"Observed battery level")
        }
        return result(null,"No reliable discharge trend yet")
    }
}
