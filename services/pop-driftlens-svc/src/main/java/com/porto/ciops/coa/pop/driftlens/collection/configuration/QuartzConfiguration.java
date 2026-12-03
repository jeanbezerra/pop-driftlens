package com.porto.ciops.coa.pop.driftlens.collection.configuration;

import com.porto.ciops.coa.pop.driftlens.assessment.job.AssessmentOutboxJob;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionExecutionJob;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionMaintenanceJob;

import org.quartz.*;
import org.springframework.context.annotation.*;

@Configuration
public class QuartzConfiguration {

    @Bean
    JobDetail schedulerJob() {
        return JobBuilder.newJob(CollectionMaintenanceJob.class)
                .withIdentity("collection-scheduler")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger schedulerTrigger(JobDetail schedulerJob) {
        return TriggerBuilder.newTrigger()
                .forJob(schedulerJob)
                .withIdentity("collection-scheduler-trigger")
                .withSchedule(
                        SimpleScheduleBuilder.repeatSecondlyForever(15)
                                .withMisfireHandlingInstructionNextWithRemainingCount())
                .build();
    }

    @Bean
    JobDetail workerOne() {
        return JobBuilder.newJob(CollectionExecutionJob.class)
                .withIdentity("collection-worker-1")
                .storeDurably()
                .build();
    }

    @Bean
    JobDetail workerTwo() {
        return JobBuilder.newJob(CollectionExecutionJob.class)
                .withIdentity("collection-worker-2")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger workerOneTrigger(
            @org.springframework.beans.factory.annotation.Qualifier("workerOne") JobDetail job) {
        return TriggerBuilder.newTrigger()
                .forJob(job)
                .withIdentity("worker-1-trigger")
                .withSchedule(SimpleScheduleBuilder.repeatSecondlyForever(2))
                .build();
    }

    @Bean
    Trigger workerTwoTrigger(
            @org.springframework.beans.factory.annotation.Qualifier("workerTwo") JobDetail job) {
        return TriggerBuilder.newTrigger()
                .forJob(job)
                .withIdentity("worker-2-trigger")
                .withSchedule(SimpleScheduleBuilder.repeatSecondlyForever(2))
                .build();
    }

    @Bean
    JobDetail outboxJob() {
        return JobBuilder.newJob(AssessmentOutboxJob.class)
                .withIdentity("assessment-outbox")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger outboxTrigger(
            @org.springframework.beans.factory.annotation.Qualifier("outboxJob") JobDetail job) {
        return TriggerBuilder.newTrigger()
                .forJob(job)
                .withIdentity("outbox-trigger")
                .withSchedule(SimpleScheduleBuilder.repeatSecondlyForever(5))
                .build();
    }

    @Bean
    AutowiringQuartzJobFactory jobFactory(
            org.springframework.beans.factory.config.AutowireCapableBeanFactory factory) {
        return new AutowiringQuartzJobFactory(factory);
    }

    @Bean
    org.springframework.boot.quartz.autoconfigure.SchedulerFactoryBeanCustomizer
            jobFactoryCustomizer(AutowiringQuartzJobFactory factory) {
        return scheduler -> scheduler.setJobFactory(factory);
    }
}
