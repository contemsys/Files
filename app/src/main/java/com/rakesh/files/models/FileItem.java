package com.rakesh.files.models;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class FileItem {
    private File file;
    private String name;
    private String formattedSize;
    private String formattedDate;
    private boolean isDirectory;
    private String type;
    private String path;
    private long size;
    private long lastModified;

    public FileItem(File file) {
        this.file = file;
        this.name = file.getName();
        this.path = file.getAbsolutePath();
        this.isDirectory = file.isDirectory();
        this.size = file.length();
        this.lastModified = file.lastModified();
        this.formattedSize = formatFileSize(size);
        this.formattedDate = formatFileDate(lastModified);
        this.type = determineFileType();
    }

    public File getFile() {
        return file;
    }

    public String getName() {
        return name;
    }

    public String getFormattedSize() {
        return formattedSize;
    }

    public String getFormattedDate() {
        return formattedDate;
    }

    public boolean isDirectory() {
        return isDirectory;
    }

    public String getType() {
        return type;
    }

    public String getPath() {
        return path;
    }

    public long getSize() {
        return size;
    }

    public long getLastModified() {
        return lastModified;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        FileItem fileItem = (FileItem) obj;
        return path.equals(fileItem.path);
    }

    @Override
    public int hashCode() {
        return path.hashCode();
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        if (isDirectory) return "";

        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format("%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    private String formatFileDate(long timestamp) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
        return dateFormat.format(new Date(timestamp));
    }

    private String determineFileType() {
        if (isDirectory) {
            return "folder";
        }

        String name = file.getName().toLowerCase();
        String extension = "";
        int lastDot = name.lastIndexOf('.');
        if (lastDot > 0 && lastDot < name.length() - 1) {
            extension = name.substring(lastDot + 1);
        }

        // Document types
        if (extension.equals("pdf")) {
            return "pdf";
        } else if (extension.equals("doc") || extension.equals("docx") ||
                extension.equals("dot") || extension.equals("dotx") ||
                extension.equals("docm") || extension.equals("dotm")) {
            return "word";
        } else if (extension.equals("xls") || extension.equals("xlsx") ||
                extension.equals("xlt") || extension.equals("xltx") ||
                extension.equals("xlsm") || extension.equals("xltm") ||
                extension.equals("csv")) {
            return "excel";
        } else if (extension.equals("ppt") || extension.equals("pptx") ||
                extension.equals("pps") || extension.equals("ppsx") ||
                extension.equals("pot") || extension.equals("potx") ||
                extension.equals("pptm") || extension.equals("ppsm")) {
            return "powerpoint";
        } else if (extension.equals("txt") || extension.equals("rtf") ||
                extension.equals("md") || extension.equals("markdown")) {
            return "text";
        } else if (extension.equals("epub") || extension.equals("mobi") ||
                extension.equals("azw") || extension.equals("azw3") ||
                extension.equals("fb2")) {
            return "ebook";
        } else if (extension.equals("one")) {
            return "onenote";
        } else if (extension.equals("vsd") || extension.equals("vsdx")) {
            return "visio";
        } else if (extension.equals("pub")) {
            return "publisher";
        } else if (extension.equals("accdb") || extension.equals("mdb")) {
            return "access";
        }

        // Image types
        else if (extension.equals("jpg") || extension.equals("jpeg") ||
                extension.equals("png") || extension.equals("gif") ||
                extension.equals("bmp") || extension.equals("webp") ||
                extension.equals("heic") || extension.equals("heif") ||
                extension.equals("tiff") || extension.equals("tif")) {
            return "image";
        } else if (extension.equals("psd") || extension.equals("ai") ||
                extension.equals("eps") || extension.equals("svg")) {
            return "design";
        } else if (extension.equals("raw") || extension.equals("arw") ||
                extension.equals("cr2") || extension.equals("nef") ||
                extension.equals("orf") || extension.equals("sr2") ||
                extension.equals("dng") || extension.equals("raf")) {
            return "rawimage";
        }

        // Video types
        else if (extension.equals("mp4") || extension.equals("avi") ||
                extension.equals("mkv") || extension.equals("mov") ||
                extension.equals("wmv") || extension.equals("flv") ||
                extension.equals("3gp") || extension.equals("webm") ||
                extension.equals("m4v") || extension.equals("mpg") ||
                extension.equals("mpeg") || extension.equals("vob")) {
            return "video";
        }

        // Audio types
        else if (extension.equals("mp3") || extension.equals("wav") ||
                extension.equals("flac") || extension.equals("aac") ||
                extension.equals("m4a") || extension.equals("ogg") ||
                extension.equals("wma") || extension.equals("aiff") ||
                extension.equals("aif") || extension.equals("mid") ||
                extension.equals("midi") || extension.equals("amr") ||
                extension.equals("opus") || extension.equals("mka")) {
            return "audio";
        }

        // Archive types
        else if (extension.equals("zip") || extension.equals("rar") ||
                extension.equals("7z") || extension.equals("tar") ||
                extension.equals("gz") || extension.equals("bz2")) {
            return "archive";
        }

        // Android types
        else if (extension.equals("apk")) {
            return "android";
        }

        // Code/Developer files
        else if (extension.equals("java") || extension.equals("kt") ||
                extension.equals("cpp") || extension.equals("c") ||
                extension.equals("h") || extension.equals("cs") ||
                extension.equals("py") || extension.equals("js") ||
                extension.equals("html") || extension.equals("css") ||
                extension.equals("xml") || extension.equals("json")) {
            return "code";
        }

        // Config files
        else if (extension.equals("ini") || extension.equals("cfg") ||
                extension.equals("conf") || extension.equals("config") ||
                extension.equals("yml") || extension.equals("yaml") ||
                extension.equals("toml")) {
            return "config";
        }

        // Database files
        else if (extension.equals("db") || extension.equals("sqlite") ||
                extension.equals("sqlite3") || extension.equals("mdf") ||
                extension.equals("ndf") || extension.equals("ldf")) {
            return "database";
        }

        // Executable files
        else if (extension.equals("exe") || extension.equals("msi") ||
                extension.equals("bat") || extension.equals("cmd") ||
                extension.equals("sh") || extension.equals("bin")) {
            return "executable";
        }

        // Font files
        else if (extension.equals("ttf") || extension.equals("otf") ||
                extension.equals("woff") || extension.equals("woff2")) {
            return "font";
        }

        // System files
        else if (extension.equals("dll") || extension.equals("so") ||
                extension.equals("sys") || extension.equals("drv")) {
            return "system";
        }

        // Log files
        else if (extension.equals("log")) {
            return "log";
        }

        // Virtual machine/disk files
        else if (extension.equals("iso") || extension.equals("vhd") ||
                extension.equals("vhdx") || extension.equals("vmdk")) {
            return "diskimage";
        }

        // Other office documents
        else if (extension.equals("odt") || extension.equals("ott") ||
                extension.equals("odp") || extension.equals("otp") ||
                extension.equals("ods") || extension.equals("ots")) {
            return "opendocument";
        }

        // Apple specific
        else if (extension.equals("pages") || extension.equals("key") ||
                extension.equals("numbers")) {
            return "appleoffice";
        }

        else {
            return "file";
        }
    }

    @Override
    public String toString() {
        return "FileItem{name='" + name + "', path='" + path + "'}";
    }
}