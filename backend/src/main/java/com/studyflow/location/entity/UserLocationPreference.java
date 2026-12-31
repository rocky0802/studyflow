package com.studyflow.location.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;

@TableName("studyflow_user_preferences")
public class UserLocationPreference {
  @TableId(type = IdType.AUTO)
  private Long id;
  @TableField("user_id")
  private Long userId;
  private String country;
  @TableField("country_code")
  private String countryCode;
  private String province;
  private String city;
  @TableField("city_code")
  private String cityCode;
  private String timezone;
  @TableField("location_source")
  private String locationSource;
  @TableField("location_updated_at")
  private Instant locationUpdatedAt;
  @TableField(value = "encrypted_amap_key", select = false)
  @com.fasterxml.jackson.annotation.JsonIgnore
  private String encryptedAmapKey;

  public Long getId() { return id; }
  public void setId(Long id) { this.id = id; }
  public Long getUserId() { return userId; }
  public void setUserId(Long userId) { this.userId = userId; }
  public String getCountry() { return country; }
  public void setCountry(String country) { this.country = country; }
  public String getCountryCode() { return countryCode; }
  public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
  public String getProvince() { return province; }
  public void setProvince(String province) { this.province = province; }
  public String getCity() { return city; }
  public void setCity(String city) { this.city = city; }
  public String getCityCode() { return cityCode; }
  public void setCityCode(String cityCode) { this.cityCode = cityCode; }
  public String getTimezone() { return timezone; }
  public void setTimezone(String timezone) { this.timezone = timezone; }
  public String getLocationSource() { return locationSource; }
  public void setLocationSource(String locationSource) { this.locationSource = locationSource; }
  public Instant getLocationUpdatedAt() { return locationUpdatedAt; }
  public void setLocationUpdatedAt(Instant locationUpdatedAt) { this.locationUpdatedAt = locationUpdatedAt; }
  public String getEncryptedAmapKey() { return encryptedAmapKey; }
  public void setEncryptedAmapKey(String encryptedAmapKey) { this.encryptedAmapKey = encryptedAmapKey; }
}
