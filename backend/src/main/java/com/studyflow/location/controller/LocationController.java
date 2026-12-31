package com.studyflow.location.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.location.dto.ManualLocationDTO;
import com.studyflow.location.dto.AmapKeyDTO;
import com.studyflow.location.vo.AmapKeyStatusVO;
import com.studyflow.location.dto.ReverseGeocodingDTO;
import com.studyflow.location.service.LocationService;
import com.studyflow.location.vo.LocationVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.function.Supplier;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/location")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class LocationController {
  private final LocationService locations;
  private final CurrentUser current;

  public LocationController(LocationService locations, CurrentUser current) {
    this.locations = locations;
    this.current = current;
  }

  @GetMapping("/amap-key")
  public ApiResponse<AmapKeyStatusVO> amapKey(HttpServletRequest request) {
    return ApiResponse.ok(locations.amapKeyStatus(current.require(request)));
  }

  @PutMapping("/amap-key")
  public ApiResponse<AmapKeyStatusVO> saveAmapKey(HttpServletRequest request, @Valid @RequestBody AmapKeyDTO body) {
    return ApiResponse.ok(locations.saveAmapKey(current.require(request), body));
  }

  @DeleteMapping("/amap-key")
  public ApiResponse<AmapKeyStatusVO> removeAmapKey(HttpServletRequest request) {
    return ApiResponse.ok(locations.removeAmapKey(current.require(request)));
  }

  @PostMapping("/reverse-geocode")
  public ApiResponse<LocationVO> reverse(HttpServletRequest request, @Valid @RequestBody ReverseGeocodingDTO body) {
    long userId = current.require(request);
    return ApiResponse.ok(locations.reverseGeocode(userId, body, timezone(request)));
  }

  @PostMapping("/reverse-geocode/save")
  public ApiResponse<LocationVO> reverseAndSave(HttpServletRequest request,
      @Valid @RequestBody ReverseGeocodingDTO body) {
    long userId = current.require(request);
    return ApiResponse.ok(locations.saveGeolocation(userId, body, timezone(request)));
  }

  @PostMapping("/manual")
  public ApiResponse<LocationVO> manual(HttpServletRequest request, @Valid @RequestBody ManualLocationDTO body) {
    return ApiResponse.ok(locations.saveManual(current.require(request), body));
  }

  @GetMapping("/current")
  public ApiResponse<LocationVO> current(HttpServletRequest request) {
    return ApiResponse.ok(locations.current(current.require(request)).orElseGet(LocationVO::empty));
  }

  private Supplier<String> timezone(HttpServletRequest request) {
    return () -> request.getHeader("X-Timezone");
  }
}
