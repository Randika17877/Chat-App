package dto;

import entity.User;
import entity.UserStatus;
import java.util.List;
import java.util.stream.Collectors;

public class UserStatusDTO {
    public int userId;
    public String userName;
    public String userProfileImage;
    public List<String> statuses;

    public UserStatusDTO(User user, List<UserStatus> statusList) {
        this.userId = user.getId();
        this.userName = user.getFirstName() + " " + user.getLastName();
        this.userProfileImage = socket.ProfileService.getProfileUrl(user.getId());
        this.statuses = statusList.stream()
                                  .map(UserStatus::getTextContent)
                                  .collect(Collectors.toList());
    }
}