package com.shadcn.admin.chats;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ChatService {
    private final ChatRepository chats;

    ChatService(ChatRepository chats) {
        this.chats = chats;
    }

    @Transactional(readOnly = true)
    public List<ChatRepository.Contact> contacts(Identity actor) {
        return bounded(chats.contacts(actor.id(), 5001), 5000, "The chat contact list");
    }

    @Transactional(readOnly = true)
    public List<ChatRepository.Conversation> list(Identity actor) {
        return bounded(chats.list(actor.id(), 501), 500, "The conversation list");
    }

    @Transactional
    public ChatRepository.Conversation start(Identity actor, List<UUID> contacts) {
        if (new HashSet<>(contacts).size() != contacts.size() || contacts.contains(actor.id())) {
            throw ApiProblem.invalid("memberIds", "Choose distinct contacts other than yourself.");
        }
        if (chats.countContacts(contacts) != contacts.size()) {
            throw ApiProblem.invalid("memberIds", "One or more selected contacts are unavailable.");
        }
        String key = contacts.size() == 1
                ? String.join(":", Stream.of(actor.id(), contacts.getFirst()).map(UUID::toString).sorted().toList())
                : null;
        UUID id = UUID.randomUUID();
        if (chats.create(id, key).isEmpty()) {
            return chats.get(actor.id(), chats.byDirectKey(key));
        }
        chats.addMember(id, actor.id());
        for (UUID contact : contacts) {
            chats.addMember(id, contact);
        }
        return chats.get(actor.id(), id);
    }

    @Transactional(readOnly = true)
    public MessagePage history(Identity actor, UUID id, long before, int limit) {
        requireMembership(actor, id);
        if (before < 1 || limit < 1 || limit > 100) {
            throw ApiProblem.invalid("limit", "Use a positive cursor and a limit between 1 and 100.");
        }
        var result = chats.history(id, before, limit + 1);
        var page = result.subList(0, Math.min(limit, result.size()));
        return new MessagePage(page.reversed(), result.size() > limit ? page.getLast().id() : null);
    }

    @Transactional
    public ChatRepository.Message send(Identity actor, UUID id, String content) {
        requireMembership(actor, id);
        if (content.indexOf(0) >= 0) {
            throw ApiProblem.invalid("content", "The message contains an invalid character.");
        }
        return chats.send(id, actor.id(), content.strip());
    }

    private void requireMembership(Identity actor, UUID id) {
        if (!chats.hasMember(id, actor.id())) {
            throw ApiProblem.missing("Conversation");
        }
    }

    private static <T> List<T> bounded(List<T> list, int limit, String name) {
        if (list.size() > limit) {
            throw ApiProblem.conflict(name + " exceeds the " + limit + "-row limit.");
        }
        return list;
    }

    record MessagePage(List<ChatRepository.Message> messages, String nextBefore) {}
}
