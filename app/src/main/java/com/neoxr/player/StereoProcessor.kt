package com.neoxr.player

import android.opengl.GLES20 as G
import android.opengl.GLES11Ext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Only the disparity field is small; displayed colour always comes from the decoder texture. */
class StereoProcessor {
    private var program=0
    private var texture=0
    private var framebuffer=0
    private val quad=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f)).apply{position(0)}

    fun render(source:Int,matrix:FloatArray,left:FloatArray,right:FloatArray):Int {
        if(program==0) {
            program=link(StereoShaders.vertex,StereoShaders.analysis)
            val ids=IntArray(1)
            G.glGenTextures(1,ids,0);texture=ids[0]
            G.glBindTexture(G.GL_TEXTURE_2D,texture)
            G.glTexImage2D(G.GL_TEXTURE_2D,0,G.GL_RGBA,384,108,0,G.GL_RGBA,G.GL_UNSIGNED_BYTE,null)
            G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_MIN_FILTER,G.GL_LINEAR)
            G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_MAG_FILTER,G.GL_LINEAR)
            G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_WRAP_S,G.GL_CLAMP_TO_EDGE)
            G.glTexParameteri(G.GL_TEXTURE_2D,G.GL_TEXTURE_WRAP_T,G.GL_CLAMP_TO_EDGE)
            G.glGenFramebuffers(1,ids,0);framebuffer=ids[0]
            G.glBindFramebuffer(G.GL_FRAMEBUFFER,framebuffer)
            G.glFramebufferTexture2D(G.GL_FRAMEBUFFER,G.GL_COLOR_ATTACHMENT0,G.GL_TEXTURE_2D,texture,0)
            check(G.glCheckFramebufferStatus(G.GL_FRAMEBUFFER)==G.GL_FRAMEBUFFER_COMPLETE)
        }
        G.glBindFramebuffer(G.GL_FRAMEBUFFER,framebuffer)
        G.glViewport(0,0,384,108)
        G.glUseProgram(program)
        G.glActiveTexture(G.GL_TEXTURE0)
        G.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,source)
        G.glUniform1i(G.glGetUniformLocation(program,"uTex"),0)
        G.glUniformMatrix4fv(G.glGetUniformLocation(program,"uSt"),1,false,matrix,0)
        G.glUniform2f(G.glGetUniformLocation(program,"uScale"),left[0],left[1])
        G.glUniform2f(G.glGetUniformLocation(program,"uLeft"),left[2],left[3])
        G.glUniform2f(G.glGetUniformLocation(program,"uRight"),right[2],right[3])
        val attr=G.glGetAttribLocation(program,"aPos")
        quad.position(0);G.glVertexAttribPointer(attr,2,G.GL_FLOAT,false,0,quad)
        G.glEnableVertexAttribArray(attr)
        G.glDrawArrays(G.GL_TRIANGLE_STRIP,0,4)
        G.glDisableVertexAttribArray(attr)
        G.glBindFramebuffer(G.GL_FRAMEBUFFER,0)
        return texture
    }

    companion object {
        fun link(vertex:String,fragment:String):Int {
            fun shader(type:Int,source:String):Int {
                val s=G.glCreateShader(type)
                G.glShaderSource(s,source);G.glCompileShader(s)
                val status=IntArray(1);G.glGetShaderiv(s,G.GL_COMPILE_STATUS,status,0)
                if(status[0]==0){val log=G.glGetShaderInfoLog(s);G.glDeleteShader(s);error(log)}
                return s
            }
            val vs=shader(G.GL_VERTEX_SHADER,vertex)
            val fs=try{shader(G.GL_FRAGMENT_SHADER,fragment)}catch(e:Exception){G.glDeleteShader(vs);throw e}
            val p=G.glCreateProgram()
            G.glAttachShader(p,vs);G.glAttachShader(p,fs);G.glLinkProgram(p)
            G.glDeleteShader(vs);G.glDeleteShader(fs)
            val status=IntArray(1);G.glGetProgramiv(p,G.GL_LINK_STATUS,status,0)
            if(status[0]==0){val log=G.glGetProgramInfoLog(p);G.glDeleteProgram(p);error(log)}
            return p
        }
    }
}
