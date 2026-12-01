package com.erainfotechbd.notification_service.batch;

import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.domain.SendOutcome;
import com.erainfotechbd.notification_service.mail.MailDispatcher;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

/** The send step: loads the message's attachments (one message at a time, bounded memory) and delivers it. */
@Component
public class EmailItemProcessor implements ItemProcessor<EmailRecord, SendOutcome> {

    private final EmailQueueRepository queue;
    private final MailDispatcher mail;

    public EmailItemProcessor(EmailQueueRepository queue, MailDispatcher mail) {
        this.queue = queue;
        this.mail = mail;
    }

    @Override
    public SendOutcome process(EmailRecord item) {
        return mail.send(item, queue.attachmentsOf(item.id()));
    }
}
