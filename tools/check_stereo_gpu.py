import ctypes as c, pathlib, re, time, math, json, os
c.windll.kernel32.SetErrorMode(0x8003)
print('Initializing EGL',flush=True)

base=pathlib.Path(os.environ['EGL_LIBRARY_DIR'])
import os
os.add_dll_directory(str(base))
egl=c.CDLL(str(base/'libEGL.dll')); gl=c.CDLL(str(base/'libGLESv2.dll'))
def fn(lib,name,restype,args):
    f=getattr(lib,name); f.restype=restype; f.argtypes=args; return f
I=c.c_int; U=c.c_uint; P=c.c_void_p; F=c.c_float
display=fn(egl,'eglGetDisplay',P,[P])(None)
assert fn(egl,'eglInitialize',U,[P,P,P])(display,None,None)
assert fn(egl,'eglBindAPI',U,[U])(0x30A0)
attrs=(I*13)(0x3033,1,0x3040,4,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038)
config=P(); count=I()
assert fn(egl,'eglChooseConfig',U,[P,P,P,I,P])(display,attrs,c.byref(config),1,c.byref(count)) and count.value
surface=fn(egl,'eglCreatePbufferSurface',P,[P,P,P])(display,config,(I*5)(0x3057,384,0x3056,108,0x3038))
context=fn(egl,'eglCreateContext',P,[P,P,P,P])(display,config,None,(I*3)(0x3098,2,0x3038))
assert fn(egl,'eglMakeCurrent',U,[P,P,P,P])(display,surface,surface,context)
print('EGL initialized',flush=True)
for name,rest,args in [
 ('glCreateShader',U,[U]),('glShaderSource',None,[U,I,P,P]),('glCompileShader',None,[U]),
 ('glGetShaderiv',None,[U,U,P]),('glGetShaderInfoLog',None,[U,I,P,P]),
 ('glCreateProgram',U,[]),('glAttachShader',None,[U,U]),('glLinkProgram',None,[U]),
 ('glGetProgramiv',None,[U,U,P]),('glGetProgramInfoLog',None,[U,I,P,P]),
 ('glUseProgram',None,[U]),('glGetUniformLocation',I,[U,c.c_char_p]),
 ('glUniform1i',None,[I,I]),('glUniform1f',None,[I,F]),('glUniform2f',None,[I,F,F]),
 ('glUniformMatrix4fv',None,[I,I,U,P]),('glGenTextures',None,[I,P]),('glBindTexture',None,[U,U]),
 ('glTexImage2D',None,[U,I,I,I,I,I,U,U,P]),('glTexParameteri',None,[U,U,I]),
 ('glActiveTexture',None,[U]),('glGetAttribLocation',I,[U,c.c_char_p]),
 ('glVertexAttribPointer',None,[U,I,U,U,I,P]),('glEnableVertexAttribArray',None,[U]),
 ('glDrawArrays',None,[U,I,I]),('glViewport',None,[I,I,I,I]),('glReadPixels',None,[I,I,I,I,U,U,P]),
 ('glGenFramebuffers',None,[I,P]),('glBindFramebuffer',None,[U,U]),
 ('glFramebufferTexture2D',None,[U,U,U,U,I]),('glFinish',None,[]),('glGetError',U,[])]:
    fn(gl,name,rest,args)
def link(v,f):
    shaders=[]
    for kind,src in [(0x8B31,v),(0x8B30,f)]:
        s=gl.glCreateShader(kind); data=c.c_char_p(src.encode()); gl.glShaderSource(s,1,c.byref(data),None); gl.glCompileShader(s)
        ok=I();gl.glGetShaderiv(s,0x8B81,c.byref(ok))
        if not ok.value:
            log=c.create_string_buffer(8192);gl.glGetShaderInfoLog(s,len(log),None,log);raise Exception(log.value.decode())
        shaders.append(s)
    p=gl.glCreateProgram()
    for s in shaders:gl.glAttachShader(p,s)
    gl.glLinkProgram(p);ok=I();gl.glGetProgramiv(p,0x8B82,c.byref(ok))
    if not ok.value:
        log=c.create_string_buffer(8192);gl.glGetProgramInfoLog(p,len(log),None,log);raise Exception(log.value.decode())
    return p
root=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/java/com/neoxr/player'
shader=(root/'StereoShaders.kt').read_text(encoding='utf-8')
strings=dict(re.findall(r'const val (\w+) = """(.*?)"""',shader,re.S))
analysis=strings['analysis']
# Compile the exact production external-texture shader as well as a CPU-uploadable equivalent.
external_supported=True
try: link(strings['vertex'],analysis)
except Exception as e: external_supported=False;print('External-texture compile failed on desktop EGL:',str(e)[:160])
analysis=analysis.replace('#extension GL_OES_EGL_image_external : require','').replace('samplerExternalOES','sampler2D')
program=link(strings['vertex'],analysis)
renderer=(root/'VrRenderer.kt').read_text(encoding='utf-8')
section=renderer[renderer.index('private fun buildProgram(experimental:'):]
vs=re.search(r'val vs = """(.*?)"""',section,re.S).group(1)
fs=re.search(r'val fs = """(.*?)"""',section,re.S).group(1)
fs=fs.replace('${if(experimental)"highp" else "mediump"}','highp').replace('${if(experimental)StereoShaders.warp else ""}',strings['warp']).replace('${if(experimental)"stereoPixel()" else "texture2D(uTex, vUV).rgb"}','stereoPixel()')
try:link(vs,fs)
except Exception:
    if external_supported:raise
warp_program=link(vs,fs.replace('#extension GL_OES_EGL_image_external : require','').replace('samplerExternalOES','sampler2D'))
def texture(w,h,data=None):
    t=U();gl.glGenTextures(1,c.byref(t));gl.glBindTexture(0x0DE1,t.value)
    gl.glTexImage2D(0x0DE1,0,0x1908,w,h,0,0x1908,0x1401,data)
    for k,v in [(0x2801,0x2601),(0x2800,0x2601),(0x2802,0x812F),(0x2803,0x812F)]:gl.glTexParameteri(0x0DE1,k,v)
    return t.value
quad=(F*8)(-1,-1,1,-1,-1,1,1,1)
identity=(F*16)(1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1)
def uniform(p,name,*values):
    loc=gl.glGetUniformLocation(p,name.encode())
    if len(values)==2:gl.glUniform2f(loc,*values)
    else:gl.glUniform1f(loc,values[0])
def signal(x,y):
    # Deterministic nonperiodic continuous texture, identical physical points in both eyes.
    return int(127+42*math.sin(x*.071+y*.113)+35*math.sin(x*.173-y*.049)+31*math.sin(x*.257+y*.199))
results=[]
for layout,varied in [('sbs',False),('tb',False),('sbs',True),('tb',True)]:
    w,h=(1536,432) if layout=='sbs' else (768,864)
    data=(c.c_ubyte*(w*h*4))()
    for y in range(h):
        for x in range(w):
            eye=(x//768) if layout=='sbs' else (0 if y>=432 else 1)
            xx=x%768; yy=y%432
            # eye1 signal shifted +15px: otherMinusSelf is +15 for eye0.
            shift=(6 if xx<384 else 18) if varied else 15
            val=signal(xx-(shift if eye else 0),yy)
            n=(y*w+x)*4
            data[n]=data[n+1]=data[n+2]=val;data[n+3]=255
    gl.glActiveTexture(0x84C0);src=texture(w,h,data)
    target=texture(384,108)
    fb=U();gl.glGenFramebuffers(1,c.byref(fb));gl.glBindFramebuffer(0x8D40,fb.value)
    gl.glFramebufferTexture2D(0x8D40,0x8CE0,0x0DE1,target,0)
    gl.glBindTexture(0x0DE1,src);gl.glUseProgram(program)
    gl.glUniform1i(gl.glGetUniformLocation(program,b'uTex'),0)
    gl.glUniformMatrix4fv(gl.glGetUniformLocation(program,b'uSt'),1,0,identity)
    if layout=='sbs':scale,left,right=(.5,1),(0,0),(.5,0)
    else:scale,left,right=(1,.5),(0,.5),(0,0)
    for name,value in [('uScale',scale),('uLeft',left),('uRight',right)]:uniform(program,name,*value)
    a=gl.glGetAttribLocation(program,b'aPos');gl.glVertexAttribPointer(a,2,0x1406,0,0,quad);gl.glEnableVertexAttribArray(a)
    gl.glViewport(0,0,384,108);gl.glDrawArrays(5,0,4)
    pixels=(c.c_ubyte*(384*108*4))();gl.glReadPixels(0,0,384,108,0x1908,0x1401,pixels)
    assert gl.glGetError()==0
    for eye in [0,1]:
        ds=[];trusted=[]
        expected=(15/768)*(1 if eye==0 else -1)
        for y in range(12,96):
            for x in range(20,172):
                if varied and 80<x<110:continue
                n=(y*384+x+eye*192)*4
                d=(pixels[n]/255+pixels[n+1]/65025-.5)*.1
                if pixels[n+2]>128:trusted.append((d,((6 if x<96 else 18)/768)*(1 if eye==0 else -1) if varied else expected))
                ds.append(d)
        assert trusted, (layout,eye,'no trusted matches')
        accurate=sum(abs(d-e)<.0025 for d,e in trusted)/len(trusted)
        assert accurate>.90,(layout,eye,accurate)
        results.append(dict(layout=layout,varied_depth=varied,eye=eye,trusted=len(trusted),accuracy=round(accurate,4),mean_disparity=sum(d for d,e in trusted)/len(trusted),expected=("6px and 18px" if varied else expected)))
    # Render the full-resolution colour image through the actual inverse-warp shader.
    gl.glActiveTexture(0x84C0);output=texture(768,432)
    gl.glFramebufferTexture2D(0x8D40,0x8CE0,0x0DE1,output,0)
    gl.glBindTexture(0x0DE1,src)
    gl.glActiveTexture(0x84C1);gl.glBindTexture(0x0DE1,target)
    gl.glUseProgram(warp_program)
    for name,value in [('uTex',0),('uDisparity',1)]:gl.glUniform1i(gl.glGetUniformLocation(warp_program,name.encode()),value)
    for name in ['uMvp','uSt']:gl.glUniformMatrix4fv(gl.glGetUniformLocation(warp_program,name.encode()),1,0,identity)
    for name,value in [('uBlack',0),('uBright',0),('uContrast',1),('uGamma',1),('uUseMap',1),('uConvergence',0)]:uniform(warp_program,name,value)
    vertices=(F*20)(-1,-1,0,0,0,1,-1,0,1,0,-1,1,0,0,1,1,1,0,1,1)
    for name,size,offset in [('aPos',3,0),('aUV',2,12)]:
        attr=gl.glGetAttribLocation(warp_program,name.encode());gl.glVertexAttribPointer(attr,size,0x1406,0,20,c.byref(vertices,offset));gl.glEnableVertexAttribArray(attr)
    gl.glViewport(0,0,768,432)
    for eye in [0,1]:
        uniform(warp_program,'uEye',eye)
        uniform(warp_program,'uUVScale',*scale)
        uniform(warp_program,'uUVOffset',*(left if eye==0 else right))
        frames=[]
        for depth in [1.0,1.5]:
            uniform(warp_program,'uDepth',depth);gl.glDrawArrays(5,0,4)
            out=(c.c_ubyte*(768*432*4))();gl.glReadPixels(0,0,768,432,0x1908,0x1401,out)
            assert gl.glGetError()==0
            frames.append(out)
        identity_error=0;changed=0;warped_error=0;original_error=0
        for y in range(40,392):
            for x in range(50,718):
                i=(y*768+x)*4
                if varied and 320<x<440:continue
                shift=(6 if x<384 else 18) if varied else 15
                original=signal(x-(shift if eye else 0),y)
                identity_error=max(identity_error,abs(frames[0][i]-original))
                if abs(frames[1][i]-frames[0][i])>3:
                    changed+=1
                    expected=signal(x-(shift if eye else 0)+(shift/4 if eye==0 else -shift/4),y)
                    warped_error+=abs(frames[1][i]-expected)
                    original_error+=abs(frames[0][i]-expected)
        assert identity_error<=1,(layout,eye,'full-resolution identity mismatch',identity_error)
        assert changed>10000,(layout,eye,'depth did not change image',changed)
        assert warped_error<original_error*.5,(layout,eye,'incorrect warp',warped_error,original_error)
        results.append(dict(layout=layout,varied_depth=varied,eye=eye,identity_max_error=identity_error,changed_pixels=changed,warp_error_ratio=round(warped_error/original_error,4)))
    gl.glActiveTexture(0x84C0)
print(json.dumps(dict(shader_compile=True,external_supported=external_supported,synthetic_matching=results),indent=2))
