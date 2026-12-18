package com.supportdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class SupportDeskApplication {

	public static void main(String[] args) {
		// Pin the JVM timezone to UTC. Timestamps are stored as timestamptz anyway, and this also
		// avoids pgJDBC sending legacy zone IDs (like "Asia/Calcutta") that new PostgreSQL rejects.
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(SupportDeskApplication.class, args);
	}

}
