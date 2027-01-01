package com.example.BackendArchitectureLab.WebSocket;

import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@Component
public class IncidentReactiveSink {

    private final Sinks.Many<OperationalIncidentVo> sink =
            Sinks.many().multicast().directBestEffort();

    public void emit(OperationalIncidentVo incidentVo) {
        if (incidentVo != null) {
            sink.tryEmitNext(incidentVo);
        }
    }

    public Flux<OperationalIncidentVo> asFlux() {
        return sink.asFlux();
    }
}
