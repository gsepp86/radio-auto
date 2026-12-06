package it.radiosmart.radioauto;

/**
 * Ponte JNI verso il driver FM del chip (app/src/main/cpp/fm.c).
 *
 * I metodi restituiscono 0 (o un valore >= 0) quando l'operazione riesce e un
 * -errno quando fallisce; le frequenze sono sempre in unita' da 10 kHz
 * (9710 = 97.10 MHz), la stessa unita' del driver.
 */
final class FmNative {

    static native int open(String path, int freq10k);

    static native int mode();

    static native int tune(int freq10k);

    static native int seek(int freq10k, int up, int threshold);

    static native int rssi();

    static native int stereo();

    static native int mute(int on);

    static native String info();

    static native void closeDevice();

    private FmNative() {
    }
}
