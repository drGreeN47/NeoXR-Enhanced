package com.neoxr.player

/** Rectified-pair block matching. No inferred/filled image pixels: uncertain areas bypass. */
object StereoShaders {
    const val vertex = """
        attribute vec2 aPos;
        varying highp vec2 vUV;
        void main() { gl_Position=vec4(aPos,0.0,1.0); vUV=aPos*0.5+0.5; }
    """
    const val analysis = """
        #extension GL_OES_EGL_image_external : require
        precision highp float;
        uniform samplerExternalOES uTex;
        uniform mat4 uSt;
        uniform vec2 uScale;
        uniform vec2 uLeft;
        uniform vec2 uRight;
        varying highp vec2 vUV;
        vec3 sampleEye(vec2 p, vec2 offset) {
            p=clamp(p,vec2(0.0001),vec2(0.9999));
            return texture2D(uTex,(uSt*vec4(p*uScale+offset,0.0,1.0)).xy).rgb;
        }
        float cost(vec2 p,float d,vec2 a,vec2 b) {
            vec2 h=vec2(1.0/192.0,0.0), v=vec2(0.0,1.0/108.0);
            vec2 q=p+vec2(d,0.0);
            vec3 diff=abs(sampleEye(p,a)-sampleEye(q,b));
            diff+=abs(sampleEye(p-h,a)-sampleEye(q-h,b));
            diff+=abs(sampleEye(p+h,a)-sampleEye(q+h,b));
            diff+=abs(sampleEye(p-v,a)-sampleEye(q-v,b));
            diff+=abs(sampleEye(p+v,a)-sampleEye(q+v,b));
            return dot(diff,vec3(0.06666667));
        }
        void main() {
            bool right=vUV.x>=0.5;
            vec2 p=vec2(fract(vUV.x*2.0),vUV.y);
            vec2 a=right?uRight:uLeft, b=right?uLeft:uRight;
            float best=10.0, second=10.0, d=0.0;
            // +/-4% of one eye's width, independent of SBS/OU packing.
            for(int i=-8;i<=8;i++) {
                float x=float(i)*0.005;
                float c=cost(p,x,a,b);
                if(c<best) { second=best; best=c; d=x; }
                else second=min(second,c);
            }
            float uniqueness=clamp((second-best)/max(second,0.0001)*5.0,0.0,1.0);
            float coarse=d;
            for(int i=-3;i<=3;i++) {
                float x=clamp(coarse+float(i)*0.00125,-0.04,0.04);
                float c=cost(p,x,a,b);
                if(c<best) { best=c; d=x; }
            }
            // Subpixel parabolic fit reduces quantized disparity steps.
            float l=cost(p,d-0.00125,a,b), r=cost(p,d+0.00125,a,b);
            float curve=l+r-2.0*best;
            if(curve>0.00001) d+=clamp((l-r)/(2.0*curve),-0.5,0.5)*0.00125;
            float texture=length(sampleEye(p+vec2(1.0/192.0,0.0),a)-sampleEye(p-vec2(1.0/192.0,0.0),a));
            float conf=uniqueness*smoothstep(0.015,0.08,texture)*(1.0-smoothstep(0.025,0.09,best));
            if(p.x<0.05 || p.x>0.95 || p.y<0.02 || p.y>0.98 || abs(d)>0.039) conf=0.0;
            vec2 encoded=fract(clamp(d/0.1+0.5,0.001,0.999)*vec2(1.0,255.0));
            encoded.x-=encoded.y/255.0;
            gl_FragColor=vec4(encoded,conf,1.0);
        }
    """

    // Included only in the experimental fragment program. The original program stays intact.
    const val warp = """
        uniform sampler2D uDisparity;
        uniform float uDepth;
        uniform float uConvergence;
        uniform float uEye;
        uniform float uUseMap;
        uniform mat4 uSt;
        uniform vec2 uUVScale;
        uniform vec2 uUVOffset;
        varying highp vec2 vEyeUV;
        vec3 disparity(vec2 p,float eye) {
            return texture2D(uDisparity,vec2(clamp(p.x,0.001,0.999)*0.5+eye*0.5,clamp(p.y,0.001,0.999))).rgb;
        }
        float decodeD(vec3 m) { return (m.r+m.g/255.0-0.5)*0.1; }
        float trusted(vec2 p) {
            vec3 a=disparity(p,uEye);
            float d=decodeD(a);
            vec3 b=disparity(p+vec2(d,0.0),1.0-uEye);
            float confidence=min(a.b,b.b)*(1.0-smoothstep(0.0015,0.004,abs(d+decodeD(b))));
            return d*smoothstep(0.35,0.75,confidence);
        }
        vec3 stereoPixel() {
            vec2 p=vEyeUV+vec2(uConvergence,0.0);
            vec2 q=p;
            if(uUseMap>0.5) {
                q.x=p.x+(uDepth-1.0)*trusted(p)*0.5;
                q.x=p.x+(uDepth-1.0)*trusted(q)*0.5;
            }
            if(q.x<0.0 || q.x>1.0 || q.y<0.0 || q.y>1.0) return vec3(0.0);
            return texture2D(uTex,(uSt*vec4(q*uUVScale+uUVOffset,0.0,1.0)).xy).rgb;
        }
    """
}
