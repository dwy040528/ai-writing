package com.ai.aiwriting;

import com.ai.aiwriting.ai.config.AiProperties;
import com.ai.aiwriting.ai.config.VectorProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({AiProperties.class, VectorProperties.class})
public class AiWritingApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiWritingApplication.class, args);
    }

}
