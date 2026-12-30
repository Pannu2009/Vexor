package com.arzh.vexor.dynamicfix.util;

import java.io.File;

public final class FileUtil {
    private FileUtil() {
    }

    /** Creates the file's parent directories, then returns the file unchanged. */
    public static File childFile(File file) {
        file.getParentFile().mkdirs();
        return file;
    }

    /** Collapses every run of '/' separators down to a single slash. */
    public static String normalize(String path) {
        int firstDoubleSlash = path.indexOf("//");
        if (firstDoubleSlash < 0) {
            return path;
        }
        StringBuilder collapsed = new StringBuilder(path.length());
        collapsed.append(path, 0, firstDoubleSlash + 1);
        boolean previousWasSlash = true;
        for (int i = firstDoubleSlash + 1; i < path.length(); i++) {
            char current = path.charAt(i);
            if (current != '/' || !previousWasSlash) {
                collapsed.append(current);
            }
            previousWasSlash = current == '/';
        }
        return collapsed.toString();
    }
}
