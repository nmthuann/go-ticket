package com.gtk.controller.advice;

import com.gtk.controller.model.enums.ResultCode;
import com.gtk.controller.model.enums.ResultUtil;
import com.gtk.controller.model.vo.ResultMessage;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Chuyển mọi exception thành {@link ResultMessage} thống nhất, không lộ stacktrace ra client.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ResultMessage<Void> handleIllegalArgument(IllegalArgumentException e) {
        return ResultUtil.error(ResultCode.PARAMS_ERROR.code(), e.getMessage());
    }

    @ExceptionHandler(RequestNotPermitted.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public ResultMessage<Void> handleRateLimit(RequestNotPermitted e) {
        return ResultUtil.error(ResultCode.RATE_LIMIT_ERROR);
    }

    @ExceptionHandler(CallNotPermittedException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ResultMessage<Void> handleCircuitOpen(CallNotPermittedException e) {
        return ResultUtil.error(ResultCode.SERVICE_UNAVAILABLE);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultMessage<Void> handleUnknown(Exception e) {
        log.error("Unhandled exception", e);
        return ResultUtil.error(ResultCode.ERROR);
    }
}
