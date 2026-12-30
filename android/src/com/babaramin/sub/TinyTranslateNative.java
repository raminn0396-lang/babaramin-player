package com.babaramin.sub;

/**
 * 100% offline on-device neural machine translation powered by TinyTranslate (Apache-2.0).
 * Zero API keys, zero internet, zero server costs.
 */
public class TinyTranslateNative {
    public static final int CTRL_AUTO = 0;
    public static final int CTRL_INFORMAL = 1 << 1;
    public static final int CTRL_FORMAL = 1 << 2;

    static {
        System.loadLibrary("tinytranslate_jni");
    }

    public static native long nativeLoad(
            String corePath,
            String srcLangPath,
            String srcInPath,
            String tgtLangPath,
            String tgtOutPath);

    public static native String nativeTranslate(long handle, String text, int beam, int ctrlMask);

    public static native void nativeFree(long handle);
}
