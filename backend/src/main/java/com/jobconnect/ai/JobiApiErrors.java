package com.jobconnect.ai;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.ApiSecurityErrorHandler.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.time.*;
import java.util.List;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes=JobiController.class)
public class JobiApiErrors {
    @ExceptionHandler(DomainException.class) public ResponseEntity<ApiError> domain(DomainException error,HttpServletRequest request){
        int status=error.getStatus();var builder=ResponseEntity.status(status);
        if(error instanceof JobiProviderGateway.ProviderFailure failure && failure.retrySeconds>0)
            builder.header("Retry-After",Long.toString(Math.max(status==429?60:1,failure.retrySeconds)));
        else if(status==429){long retry=error.getMessage().contains("ngày mai")?Duration.between(Instant.now(),LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()).toSeconds()+1:60;builder.header("Retry-After",Long.toString(Math.max(1,retry)));}
        return builder.body(new ApiError("JOBI_"+status,error.getMessage(),List.of(),Instant.now().toString(),request.getRequestURI()));
    }
}
