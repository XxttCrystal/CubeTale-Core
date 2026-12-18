package com.xxttcrystal.cube_tale_magic_lib.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem.Material;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

public final class SpearAnimation {
    private static final float RAD = (float)Math.PI / 180;
    private static final float FORWARD = .38f;

    private static float progress(float time, float start, float end) { return Mth.clamp((time-start)/(end-start),0,1); }
    private static float sine(float value) { return (1-Mth.cos((float)Math.PI*value))/2; }
    private static float square(float value) { return value*value; }
    private static float cube(float value) { return value*value*value; }
    private static float outBack(float value) { return 1+2.70158f*cube(value-1)+1.70158f*square(value-1); }
    private static float inOutBack(float value) {
        if (value<.5f) return 4*value*value*(7.189819f*value-2.5949094f)/2;
        float shifted=2*value-2;
        return (shifted*shifted*(3.5949094f*shifted+2.5949094f)+2)/2;
    }
    private static float expo(float value) {
        if (value==0 || value==1) return value;
        return (float)(value<.5f ? Math.pow(2,20.0*value-10)/2 : (2-Math.pow(2,-20.0*value+10))/2);
    }
    private static float elastic(float value) {
        if (value==0 || value==1) return value;
        double wave=Math.sin((20.0*value-11.125)*(float)Math.PI*4/9);
        return (float)(value<.5f ? -Math.pow(2,20.0*value-10)*wave/2 : Math.pow(2,-20.0*value+10)*wave/2+1);
    }
    private record Phases(float raise,float start,float middle,float end,float sway,float lower,float retract,float intensity,float slow,float fast) {
        static Phases of(Material material,float time) {
            int ready=material.delay, swayStart=ready+material.dismountTicks-20, lowerEnd=ready+material.knockbackTicks,
                    lowerStart=lowerEnd-40, last=ready+material.damageTicks;
            float raise=progress(time,0,ready), sway=progress(time,swayStart,lowerStart), retract=progress(time,last-5,last);
            float lower=1-cube(1-elastic(progress(time-20,lowerStart,lowerEnd)));
            float intensity=2*(float)Math.sqrt(1-square(sway-1))-2*(1-(float)Math.sqrt(1-square(retract)));
            return new Phases(raise,progress(raise,0,.5f),progress(raise,.5f,.8f),progress(raise,.8f,1),sway,lower,retract,intensity,
                    Mth.sin(time*19*RAD)*intensity,Mth.sin(time*30*RAD)*intensity);
        }
    }
    private static float feedback(float time) { return .4f*(1-square(square(1-progress(time,1,3)))-sine(progress(time,3,10))); }
    private static int sign(HumanoidArm arm) { return arm==HumanoidArm.RIGHT ? 1 : -1; }

    public static void firstAttack(PoseStack pose,HumanoidArm arm,float swing) {
        float windup=sine(progress(swing,0,.05f)), thrust=outBack(progress(swing,.05f,.2f)), recover=expo(progress(swing,.4f,1));
        pose.translate(sign(arm)*.1f*(windup-thrust),-.075f*(windup-recover),.65f*(windup-thrust));
        pose.mulPose(Axis.XP.rotationDegrees(-70*(windup-recover)));
        pose.translate(0,0,-.25*(recover-thrust));
    }
    public static void firstUse(PoseStack pose,HumanoidArm arm,Material material,float time,float hitTime) {
        var phase=Phases.of(material,time); int side=sign(arm);
        pose.translate(side*(phase.raise*.15f-phase.end*.05f-phase.sway*.1f+phase.slow*.005f),
                -phase.raise*.075f+phase.middle*.075f+phase.fast*.01f,phase.start*.05-phase.end*.05+phase.slow*.005f);
        pose.rotateAround(Axis.XP.rotationDegrees(-65*inOutBack(phase.raise)-35*phase.lower+100*phase.retract-.5f*phase.fast),0,.1f,0);
        pose.rotateAround(Axis.YN.rotationDegrees(side*(-90*progress(phase.raise,.5f,.55f)+90*phase.sway+2*phase.slow)),side*.15f,0,0);
        pose.translate(0,-feedback(hitTime),0);
    }
    public static void armPose(ModelPart arm,ModelPart head,HumanoidArm side,Material material,float time,boolean swimmingOrFlying) {
        int sign=sign(side);
        arm.yRot=Mth.clamp((head.yRot-.1f*sign)/RAD,-60,60)*RAD;
        arm.xRot=Mth.clamp((head.xRot-(float)Math.PI/2+.8f-(swimmingOrFlying?.9599311f:0))/RAD,-120,30)*RAD;
        if(time<=0) return;
        var phase=Phases.of(material,time);
        arm.yRot-=sign*phase.fast*RAD*phase.intensity;
        arm.zRot-=sign*phase.slow*RAD*phase.intensity*.5f;
        arm.xRot+=RAD*(-40*phase.start+30*phase.middle-20*phase.end+20*phase.lower+10*phase.retract+.6f*phase.slow*phase.intensity);
    }
    public static void thirdAttackArm(HumanoidModel<?> model,HumanoidArm side,float swing) {
        float twist=Mth.sin(Mth.sqrt(swing)*(float)(Math.PI*2))*.2f*sign(side);
        model.body.yRot=twist;
        model.rightArm.z=Mth.sin(twist)*5; model.rightArm.x=-Mth.cos(twist)*5;
        model.leftArm.z=-model.rightArm.z; model.leftArm.x=-model.rightArm.x;
        var arm=side==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
        arm.xRot+=RAD*(90*sine(progress(swing,0,.05f))-120*square(progress(swing,.05f,.2f))+30*expo(progress(swing,.4f,1)));
    }
    public static void thirdAttackItem(PoseStack pose,float swing) {
        float thrust=square(progress(swing,.05f,.2f)), recover=expo(progress(swing,.4f,1));
        pose.rotateAround(Axis.XN.rotationDegrees(70*(thrust-recover)),0,-.125f,.125f);
        pose.translate(0,FORWARD*(thrust-recover),0);
    }
    public static void thirdUseItem(PoseStack pose,HumanoidArm arm,Material material,float time,float hitTime,float swing) {
        if(time==0) return;
        var phase=Phases.of(material,time);
        float thrust=square(progress(swing,.05f,.2f)), recover=expo(progress(swing,.4f,1)), recoil=feedback(hitTime);
        pose.translate(0,-recoil*.4,-FORWARD*(1-outBack(1-phase.raise)-phase.retract)+recoil);
        pose.rotateAround(Axis.XN.rotationDegrees(70*(phase.raise-phase.retract)-40*(thrust-recover)),0,-.03125f,.125f);
        pose.rotateAround(Axis.YP.rotationDegrees(sign(arm)*90*(phase.raise-phase.sway+3*recover+thrust)),0,0,.125f);
    }
    private SpearAnimation() {}
}
