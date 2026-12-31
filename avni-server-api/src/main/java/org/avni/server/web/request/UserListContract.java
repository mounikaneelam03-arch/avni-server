package org.avni.server.web.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.avni.server.domain.User;
import org.avni.server.domain.UserGroup;
import org.joda.time.DateTime;

import java.util.List;
import java.util.stream.Collectors;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserListContract {
    private Long id;
    private String uuid;
    private String username;
    private String name;
    private String email;
    private String phoneNumber;
    private Long organisationId;
    private Long catchmentId;
    private String catchmentName;
    private boolean voided;
    private boolean disabledInCognito;
    private String status;
    private List<UserGroupItem> userGroups;
    private DateTime lastSyncTime;
    private String appVersion;
    private String database;

    public static UserListContract from(User user,
                                        String catchmentName,
                                        DateTime lastSyncTime,
                                        String appVersion,
                                        String database) {
        UserListContract contract = new UserListContract();
        contract.setId(user.getId());
        contract.setUuid(user.getUuid());
        contract.setUsername(user.getUsername());
        contract.setName(user.getName());
        contract.setEmail(user.getEmail());
        contract.setPhoneNumber(user.getPhoneNumber());
        contract.setOrganisationId(user.getOrganisationId());
        contract.setCatchmentId(user.getCatchmentId().orElse(null));
        contract.setCatchmentName(catchmentName);
        contract.setVoided(Boolean.TRUE.equals(user.isVoided()));
        contract.setDisabledInCognito(user.isDisabledInCognito());
        contract.setStatus(resolveStatus(user));
        contract.setUserGroups(user.getUserGroups().stream()
                .map(UserGroupItem::from)
                .collect(Collectors.toList()));
        contract.setLastSyncTime(lastSyncTime);
        contract.setAppVersion(appVersion);
        contract.setDatabase(database);
        return contract;
    }

    private static String resolveStatus(User user) {
        if (Boolean.TRUE.equals(user.isVoided())) {
            return "Deleted";
        }
        if (user.isDisabledInCognito()) {
            return "Disabled";
        }
        return "Active";
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public Long getOrganisationId() { return organisationId; }
    public void setOrganisationId(Long organisationId) { this.organisationId = organisationId; }

    public Long getCatchmentId() { return catchmentId; }
    public void setCatchmentId(Long catchmentId) { this.catchmentId = catchmentId; }

    public String getCatchmentName() { return catchmentName; }
    public void setCatchmentName(String catchmentName) { this.catchmentName = catchmentName; }

    public boolean isVoided() { return voided; }
    public void setVoided(boolean voided) { this.voided = voided; }

    public boolean isDisabledInCognito() { return disabledInCognito; }
    public void setDisabledInCognito(boolean disabledInCognito) { this.disabledInCognito = disabledInCognito; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public List<UserGroupItem> getUserGroups() { return userGroups; }
    public void setUserGroups(List<UserGroupItem> userGroups) { this.userGroups = userGroups; }

    public DateTime getLastSyncTime() { return lastSyncTime; }
    public void setLastSyncTime(DateTime lastSyncTime) { this.lastSyncTime = lastSyncTime; }

    public String getAppVersion() { return appVersion; }
    public void setAppVersion(String appVersion) { this.appVersion = appVersion; }

    public String getDatabase() { return database; }
    public void setDatabase(String database) { this.database = database; }

    public static class UserGroupItem {
        private Long groupId;
        private String groupName;
        private boolean voided;

        public static UserGroupItem from(UserGroup userGroup) {
            UserGroupItem item = new UserGroupItem();
            item.setGroupId(userGroup.getGroupId());
            item.setGroupName(userGroup.getGroupName());
            item.setVoided(userGroup.isVoided());
            return item;
        }

        public Long getGroupId() { return groupId; }
        public void setGroupId(Long groupId) { this.groupId = groupId; }

        public String getGroupName() { return groupName; }
        public void setGroupName(String groupName) { this.groupName = groupName; }

        public boolean isVoided() { return voided; }
        public void setVoided(boolean voided) { this.voided = voided; }
    }
}
