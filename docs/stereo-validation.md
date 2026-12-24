# Experimental stereo validation

Run Android build and unit tests with JDK 17 / Android SDK 35:

    ./gradlew assembleDebug testDebugUnitTest

For the separate desktop GPU check, provide an installed EGL/GLES2 implementation
with GL_OES_EGL_image_external support and its dependent DLLs. No third-party
binaries are distributed here. On Windows, set EGL_LIBRARY_DIR to the directory
containing libEGL.dll and libGLESv2.dll, then run:

    python tools/check_stereo_gpu.py

The check compiles the production external-texture analysis and warp shaders.
It uses sampler2D equivalents with CPU-uploaded synthetic source textures to execute
analysis and full-resolution warping in a pbuffer. It covers both SBS and OU, both
eyes, uniform disparity and a two-depth scene, neutral identity and non-neutral
inverse warps. It is an algorithm check, not an Android decoder/integration test or
an image quality benchmark. The committed results are from desktop ANGLE and do
not measure target phone frame rate. The identity comparison is on the synthetic
image and must not be interpreted as a general guarantee of lossless processing.

Manual device checks still needed: Full SBS and Full OU at native source resolution,
legacy 3D, picture controls and eye swap; On/Off and Original/Processed; save/reopen,
reset; paused seeking; GL context recreation; phone and glasses output; VR sources,
occlusions, fine/repeated textures, scene cuts; dropped frames, GPU heat and battery.