package cn.openwtu.ichaoxingboard

/**
 * JNI bridge to the nodejs-mobile libnode.so runtime.
 * Node executes the same bundled desktop backend on a background thread.
 */
object NodeRunner {
    init {
        System.loadLibrary("native-lib")
        System.loadLibrary("node")
    }

    external fun startNodeWithArguments(arguments: Array<String>): Int
}
