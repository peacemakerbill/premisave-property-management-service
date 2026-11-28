package com.premisave.property.entity;

import com.premisave.property.enums.JobStatus;
import lombok.Data;

import java.time.LocalDateTime;

/** One line of the job's timeline, shown to both sides. */
@Data
public class JobEvent {

    private JobStatus status;
    private String text;
    private String actorName;
    private LocalDateTime at = LocalDateTime.now();

    public JobEvent() {
    }

    public JobEvent(JobStatus status, String text, String actorName) {
        this.status = status;
        this.text = text;
        this.actorName = actorName;
    }
}
