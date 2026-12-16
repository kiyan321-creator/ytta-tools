package com.kiyan.yttatools;

interface IUserService {
    void destroy() = 57320;
    void exit() = 1;
    String installZip(String zipPath, boolean autoBackup) = 2;
    String restoreBackup() = 3;
    String clearCache() = 4;
}
