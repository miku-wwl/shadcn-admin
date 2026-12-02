export type Contact = {
  id: string
  name: string
  username: string
}

export type Message = {
  id: string
  senderId: string
  senderName: string
  content: string
  createdAt: string
}

export type Conversation = {
  id: string
  title: string
  subtitle: string
  updatedAt: string
  lastMessage: Message | null
}
