use jni_sys::{jclass, jint, jobject, JNIEnv};

mod drone;
mod jet;

#[no_mangle]
pub extern "system" fn Java_io_github_genichimaruo_singulo_nativeaccel_NativeAcceleration_abiVersion(
    _env: *mut JNIEnv,
    _class: jclass,
) -> jint {
    1
}

/// Returns the full backing region of a direct java.nio.ByteBuffer. Positions and limits
/// belong to the Java wrapper. Callers validate lengths, alignment, and exclusive access
/// before constructing typed views, and keep every view within the current JNI call.
unsafe fn direct_buffer(env: *mut JNIEnv, buffer: jobject) -> Option<(*mut u8, usize)> {
    if env.is_null() || buffer.is_null() {
        return None;
    }
    let api = (*env).as_ref()?;
    let capacity = usize::try_from(api.GetDirectBufferCapacity?(env, buffer)).ok()?;
    let address = api.GetDirectBufferAddress?(env, buffer).cast::<u8>();
    if address.is_null() || capacity > isize::MAX as usize {
        return None;
    }
    Some((address, capacity))
}
