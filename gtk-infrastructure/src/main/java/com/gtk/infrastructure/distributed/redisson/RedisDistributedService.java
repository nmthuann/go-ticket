package com.gtk.infrastructure.distributed.redisson;

import java.util.concurrent.TimeUnit;

public interface RedisDistributedService {
    RedisDistributedLocker getDistributedLock(String lockKey);

}
