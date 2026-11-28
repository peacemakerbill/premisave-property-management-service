package com.premisave.property.client;

import com.premisave.property.dto.request.auth_service.SocialActionRequest;
import com.premisave.property.dto.response.*;
import com.premisave.property.dto.technician.TechnicianDtos.PageDto;
import com.premisave.property.dto.technician.TechnicianDtos.RatingCall;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianDto;
import com.premisave.property.dto.technician.TechnicianDtos.TechnicianReviewDto;
import com.premisave.property.dto.response.auth_service.ProfileViewResponse;
import com.premisave.property.dto.response.auth_service.ProfileViewStats;
import com.premisave.property.dto.response.auth_service.PublicProfileViewStats;
import com.premisave.property.dto.response.auth_service.ReviewDto;
import com.premisave.property.dto.response.auth_service.SocialActionResponse;
import com.premisave.property.dto.response.auth_service.UserInteractionDto;
import com.premisave.property.dto.response.auth_service.WhoIViewedResponse;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@FeignClient(
    name = "auth-service",
    url = "${auth-service.url:http://localhost:8080}"
)
public interface AuthServiceClient {

    @GetMapping("/internal/users/{userId}")
    UserDto getUserById(@PathVariable String userId,
                        @RequestHeader("X-API-Key") String apiKey);

    @GetMapping("/internal/users/email/{email}")
    UserDto getUserByEmail(@PathVariable String email,
                           @RequestHeader("X-API-Key") String apiKey);

    // ---- Technicians (the auth service owns accounts, skills, availability and ratings) ----

    @GetMapping("/internal/technicians")
    PageDto<TechnicianDto> searchTechnicians(@RequestParam(required = false) String category,
                                             @RequestParam(required = false) String q,
                                             @RequestParam(required = false) Double lat,
                                             @RequestParam(required = false) Double lng,
                                             @RequestParam(required = false) Double maxKm,
                                             @RequestParam boolean availableOnly,
                                             @RequestParam boolean inServiceAreaOnly,
                                             @RequestParam(required = false) Double minRating,
                                             @RequestParam(required = false) String sort,
                                             @RequestParam int page,
                                             @RequestParam int size,
                                             @RequestHeader("X-API-Key") String apiKey);

    @GetMapping("/internal/technicians/{userId}")
    TechnicianDto getTechnician(@PathVariable String userId,
                                @RequestParam(required = false) Double lat,
                                @RequestParam(required = false) Double lng,
                                @RequestHeader("X-API-Key") String apiKey);

    @GetMapping("/internal/technicians/{userId}/reviews")
    List<TechnicianReviewDto> getTechnicianReviews(@PathVariable String userId,
                                         @RequestParam int limit,
                                         @RequestHeader("X-API-Key") String apiKey);

    @PostMapping("/internal/technicians/{userId}/ratings")
    TechnicianReviewDto rateTechnician(@PathVariable String userId,
                             @RequestBody RatingCall body,
                             @RequestHeader("X-API-Key") String apiKey);

    @PostMapping("/internal/technicians/{userId}/job-completed")
    Map<String, String> technicianJobCompleted(@PathVariable String userId,
                                               @RequestHeader("X-API-Key") String apiKey);

    @GetMapping("/profile/me")
    UserDto getMyProfile(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/user/{userId}")
    UserDto getUserPublicProfile(@PathVariable String userId,
                                  @RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/search")
    List<UserDto> searchUsersRaw(@RequestParam String query,
                                  @RequestHeader("Authorization") String authHeader);

    default List<UserDto> searchUsers(String query, String authHeader) {
        if (query == null || query.trim().isEmpty()) {
            return List.of();
        }
        return searchUsersRaw(query.trim(), authHeader);
    }

    @GetMapping("/profile/all")
    List<UserDto> getAllUsers(@RequestHeader("Authorization") String authHeader);

    @PostMapping("/profile/views/{targetId}")
    ProfileViewResponse recordProfileView(@PathVariable String targetId,
                                           @RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/views/who-viewed-me")
    List<ProfileViewResponse> getWhoViewedMe(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/views/who-i-viewed")
    List<WhoIViewedResponse> getWhoIViewed(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/views/my-stats")
    ProfileViewStats getMyProfileViewStats(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/views/stats")
    ProfileViewStats getMyStatsViaStatsEndpoint(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/profile/views/stats/{userId}")
    PublicProfileViewStats getUserViewStats(@PathVariable String userId,
                                             @RequestHeader("Authorization") String authHeader);

    @PostMapping("/social/like")
    SocialActionResponse likeUser(@RequestBody SocialActionRequest request,
                                   @RequestHeader("Authorization") String authHeader);

    @DeleteMapping("/social/unlike/{targetId}")
    SocialActionResponse unlikeUser(@PathVariable String targetId,
                                     @RequestHeader("Authorization") String authHeader);

    @PostMapping("/social/follow")
    SocialActionResponse followUser(@RequestBody SocialActionRequest request,
                                     @RequestHeader("Authorization") String authHeader);

    @DeleteMapping("/social/unfollow/{targetId}")
    SocialActionResponse unfollowUser(@PathVariable String targetId,
                                       @RequestHeader("Authorization") String authHeader);

    @PostMapping("/social/review")
    SocialActionResponse reviewUser(@RequestBody SocialActionRequest request,
                                     @RequestHeader("Authorization") String authHeader);

    @PutMapping("/social/review")
    SocialActionResponse editReview(@RequestBody SocialActionRequest request,
                                     @RequestHeader("Authorization") String authHeader);

    @DeleteMapping("/social/review/{reviewId}")
    SocialActionResponse deleteReview(@PathVariable String reviewId,
                                       @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/reviews/{targetId}")
    List<ReviewDto> getUserReviews(@PathVariable String targetId,
                                    @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/stats/{userId}")
    UserInteractionDto getUserStats(@PathVariable String userId,
                                     @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-likes")
    List<UserDto> getMyLikedUsers(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-following")
    List<UserDto> getMyFollowingUsers(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-likers")
    List<UserDto> getMyLikers(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-followers")
    List<UserDto> getMyFollowers(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-reviews")
    List<ReviewDto> getMyReviews(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/my-written-reviews")
    List<ReviewDto> getMyWrittenReviews(@RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/like/status/{targetId}")
    Map<String, Boolean> getLikeStatus(@PathVariable String targetId,
                                        @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/follow/status/{targetId}")
    Map<String, Boolean> getFollowStatus(@PathVariable String targetId,
                                          @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/review/status/{targetId}")
    Map<String, Boolean> getReviewStatus(@PathVariable String targetId,
                                          @RequestHeader("Authorization") String authHeader);

    @GetMapping("/social/follow/mutual/{targetId}")
    Map<String, Boolean> getMutualFollowStatus(@PathVariable String targetId,
                                                @RequestHeader("Authorization") String authHeader);
}