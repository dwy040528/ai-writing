package com.ai.aiwriting.novel.plot.index;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.novel.outline-index.scheduling-enabled", havingValue = "true", matchIfMissing = true)
class PlotOutlineIndexScheduling {}
