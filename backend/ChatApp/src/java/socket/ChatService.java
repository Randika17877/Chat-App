package socket;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import entity.Chat;
import entity.FriendList;
import entity.Status;
import entity.User;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.websocket.Session;
import org.hibernate.Criteria;
import org.hibernate.Transaction;
import org.hibernate.criterion.Criterion;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Restrictions;
import util.HibernateUtil;

public class ChatService {

    private static final ConcurrentHashMap<Integer, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final Gson GSON = new GsonBuilder().setDateFormat("yyyy-MM-dd'T'HH:mm:ss").create();
    public static final String URL = "https://35c20626aff5.ngrok-free.app/";

    // ... (register, unregister, sendToUser methods remain the same) ...
     public static void register(int userId, Session session) {
        SESSIONS.put(userId, session);
    }

    public static void unregister(int userId) {
        SESSIONS.remove(userId);
    }

    public static void sendToUser(int userId, Object payload) {
        Session ws = SESSIONS.get(userId);
        if (ws != null && ws.isOpen()) {
            try {
                System.out.println(GSON.toJson(payload));
                ws.getBasicRemote().sendText(GSON.toJson(payload));
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    // --- HELPER METHOD FOR STATUS UPDATES ---
    private static Map<String, Object> createStatusUpdateEnvelope(int messageId, Status newStatus) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("type", "message_status_update");
        JsonObject payload = new JsonObject();
        payload.addProperty("messageId", messageId);
        payload.addProperty("status", newStatus.toString());
        envelope.put("payload", payload);
        return envelope;
    }

    // ... (getFriendChatsForUser, deliverChat, friendListEnvelope, getChatHistory, singleChatEnvelope methods remain the same but are included here for context) ...
    
    // This is a simplified version of your existing method for context
    public static void saveNewChat(int userId, int friendId, String message) {
        org.hibernate.Session s = HibernateUtil.getSessionFactory().openSession();
        Transaction tr = s.beginTransaction();

        User me = (User) s.get(User.class, userId);
        User friend = (User) s.get(User.class, friendId);

        // Friend List logic remains the same...

        Chat chat = new Chat();
        chat.setFrom(me);
        chat.setTo(friend);
        chat.setMessage(message);
        chat.setCreatedAt(new Date());
        chat.setUpdatedAt(new Date());
        chat.setFiles("FILE:");
        chat.setStatus(Status.SENT); // Start as SENT

        // --- NEW LOGIC FOR DELIVERED STATUS ---
        Session recipientSession = SESSIONS.get(friendId);
        if (recipientSession != null && recipientSession.isOpen()) {
            // If the recipient is connected, mark as DELIVERED immediately
            chat.setStatus(Status.DELIVERED);
        }

        s.save(chat);
        tr.commit();
        s.close();

        // Notify both users about the new message
        Map<String, Object> newMsgEnvelope = new HashMap<>();
        newMsgEnvelope.put("type", "new_message");
        newMsgEnvelope.put("payload", chat);
        sendToUser(userId, newMsgEnvelope);
        sendToUser(friendId, newMsgEnvelope);

        // If it was delivered, send a status update back to the sender
        if (chat.getStatus() == Status.DELIVERED) {
            Map<String, Object> statusUpdateEnvelope = createStatusUpdateEnvelope(chat.getId(), Status.DELIVERED);
            sendToUser(userId, statusUpdateEnvelope);
        }

        // Update home screen chat lists for both users
        sendToUser(userId, friendListEnvelope(getFriendChatsForUser(userId)));
        sendToUser(friendId, friendListEnvelope(getFriendChatsForUser(friendId)));
    }
    
    // --- NEW METHOD TO MARK MESSAGES AS READ ---
    public static void markMessagesAsRead(int userId, int friendId) {
        org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession();
        Transaction tr = session.beginTransaction();

        try {
            Criteria c = session.createCriteria(Chat.class);
            c.add(Restrictions.eq("from.id", friendId)); // Messages FROM the friend
            c.add(Restrictions.eq("to.id", userId));     // TO me
            c.add(Restrictions.ne("status", Status.READ)); // That are NOT already READ

            List<Chat> unreadMessages = c.list();
            if (unreadMessages.isEmpty()) {
                tr.commit();
                return;
            }

            for (Chat chat : unreadMessages) {
                chat.setStatus(Status.READ);
                session.update(chat);
            }
            
            tr.commit();
            
            // After successful commit, notify the original sender (the friend) that messages were read
            for (Chat chat : unreadMessages) {
                Map<String, Object> statusUpdateEnvelope = createStatusUpdateEnvelope(chat.getId(), Status.READ);
                sendToUser(friendId, statusUpdateEnvelope); // Notify the friend
            }

        } finally {
            if (session.isOpen()) {
                session.close();
            }
        }
    }
    
    // Other existing methods like getFriendChatsForUser, etc.
     public static List<ChatSummary> getFriendChatsForUser(int userId) {
        org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession();
        try {
            Criteria friendListCriteria = session.createCriteria(FriendList.class);
            friendListCriteria.add(Restrictions.eq("userId.id", userId));
            friendListCriteria.add(Restrictions.eq("status", Status.ACTIVE));
            List<FriendList> friendList = friendListCriteria.list();// my friends list

            Map<Integer, ChatSummary> map = new LinkedHashMap<>();
            for (FriendList fl : friendList) {
                User myFriend = fl.getFriendId();
                Criteria c1 = session.createCriteria(Chat.class);
                Criterion rest1 = Restrictions.and(Restrictions.eq("from.id", userId),
                        Restrictions.eq("to.id", myFriend.getId()));
                Criterion rest2 = Restrictions.and(Restrictions.eq("from.id", myFriend.getId()),
                        Restrictions.eq("to.id", userId));
                Criterion rest3 = Restrictions.or(rest1, rest2);
                c1.add(rest3);
                c1.addOrder(Order.desc("updatedAt"));

                List<Chat> chats = c1.list();

                if (!chats.isEmpty()) {

                    int unread = 0;
                    for (Chat c : chats) {
                        if (c.getFrom().getId() == myFriend.getId()
                                && c.getTo().getId() == userId
                                && c.getStatus().equals(Status.DELIVERED)) {
                            unread += 1;
                        }
                    }
                    if (!map.containsKey(myFriend.getId())) {
                        String profileImage = ProfileService.getProfileUrl(myFriend.getId());
                        map.put(myFriend.getId(), new ChatSummary(
                                myFriend.getId(),
                                myFriend.getFirstName() + " " + myFriend.getLastName(),
                                chats.get(0).getMessage(),
                                chats.get(0).getUpdatedAt(),
                                unread,
                                profileImage
                        ));
                    }
                }
            }

            return new ArrayList<>(map.values());
        } finally {
            session.close();
        }
    }

    public static Map<String, Object> friendListEnvelope(List<ChatSummary> list) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("type", "friend_list");
        envelope.put("payload", list);
        return envelope;
    }

    public static List<Chat> getChatHistory(int userId, int friendId) {
        org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession();
        try {
            Criteria c = session.createCriteria(Chat.class);
            c.add(Restrictions.or(
                    Restrictions.and(
                            Restrictions.eq("from.id", userId),
                            Restrictions.eq("to.id", friendId)
                    ),
                    Restrictions.and(
                            Restrictions.eq("from.id", friendId),
                            Restrictions.eq("to.id", userId)
                    )
            ));
            c.addOrder(Order.desc("createdAt"));
            List<Chat> list = c.list();

            return list;
        } finally {
            session.close();
        }
    }

    public static Map<String, Object> singleChatEnvelope(List<Chat> chats) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("type", "single_chat");
        envelope.put("payload", chats);

        return envelope;
    }
}