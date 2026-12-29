                maxSizeBytes ?: (Files.getFileStore(path).totalSpace * maxSizeRatio).toLong()
