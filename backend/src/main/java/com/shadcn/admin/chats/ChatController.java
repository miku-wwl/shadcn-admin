package com.shadcn.admin.chats;

import com.shadcn.admin.security.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chats")
class ChatController {
    private final ChatService chats;

    ChatController(ChatService chats) {
        this.chats = chats;
    }

    @GetMapping("/contacts")
    List<ChatRepository.Contact> contacts(@AuthenticationPrincipal Identity actor) {
        return chats.contacts(actor);
    }

    @GetMapping("/conversations")
    List<ChatRepository.Conversation> list(@AuthenticationPrincipal Identity actor) {
        return chats.list(actor);
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    ChatRepository.Conversation start(@AuthenticationPrincipal Identity actor, @RequestBody @Valid Recipients input) {
        return chats.start(actor, input.memberIds());
    }

    @GetMapping("/conversations/{id}/messages")
    ChatService.MessagePage history(@AuthenticationPrincipal Identity actor, @PathVariable UUID id,
                                    @RequestParam(defaultValue = "9223372036854775807") long before,
                                    @RequestParam(defaultValue = "50") int limit) {
        return chats.history(actor, id, before, limit);
    }

    @PostMapping("/conversations/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    ChatRepository.Message send(@AuthenticationPrincipal Identity actor, @PathVariable UUID id,
                                 @RequestBody @Valid Send input) {
        return chats.send(actor, id, input.content());
    }

    record Recipients(@NotNull @Size(min = 1, max = 20) List<@NotNull UUID> memberIds) {}
    record Send(@NotBlank @Size(max = 4000) String content) {}
}
