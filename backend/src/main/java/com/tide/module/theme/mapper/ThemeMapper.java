package com.tide.module.theme.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/** 主题、壁纸、自定义配色（FR-60~64）。 */
@Mapper
public interface ThemeMapper {

    @Select("""
            SELECT id, code, name, tokens, dark, group_code, group_title, group_subtitle, description
            FROM theme_preset WHERE enabled = 1
            ORDER BY group_code, sort_no, id
            """)
    List<Map<String, Object>> listPresets();

    @Select("""
            SELECT id, code, name, tokens, dark, group_code FROM theme_preset
            WHERE code = #{code} AND enabled = 1
            """)
    Map<String, Object> presetByCode(@Param("code") String code);

    @Select("""
            SELECT id, name, file_key, thumb_key, vip_only FROM wallpaper
            WHERE enabled = 1 AND deleted = 0 AND uploaded_by IS NULL
            ORDER BY vip_only, id
            """)
    List<Map<String, Object>> listWallpapers();

    @Select("""
            SELECT id, name, file_key, vip_only FROM wallpaper
            WHERE id = #{id} AND enabled = 1 AND deleted = 0
            """)
    Map<String, Object> wallpaper(@Param("id") Long id);

    @Select("""
            SELECT preset_code, dark_mode, font_scale, wallpaper_id, background_mode,
                   wallpaper_opacity, wallpaper_blur, wallpaper_fit, auto_switch,
                   emotion_follow, day_preset, night_preset, switch_at, updated_at
            FROM user_theme WHERE user_id = #{userId}
            """)
    Map<String, Object> current(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO user_theme
                (user_id, preset_code, dark_mode, font_scale, wallpaper_id, background_mode,
                 wallpaper_opacity, wallpaper_blur, wallpaper_fit, auto_switch, emotion_follow,
                 day_preset, night_preset, switch_at, updated_at)
            VALUES (#{userId}, #{preset}, #{dark}, #{fontScale}, #{wallpaperId}, #{mode},
                    #{opacity}, #{blur}, #{fit}, #{autoSwitch}, #{emotionFollow},
                    #{dayPreset}, #{nightPreset}, #{switchAt}, NOW(3))
            ON DUPLICATE KEY UPDATE
                preset_code = VALUES(preset_code), dark_mode = VALUES(dark_mode),
                font_scale = VALUES(font_scale), wallpaper_id = VALUES(wallpaper_id),
                background_mode = VALUES(background_mode),
                wallpaper_opacity = VALUES(wallpaper_opacity),
                wallpaper_blur = VALUES(wallpaper_blur), wallpaper_fit = VALUES(wallpaper_fit),
                auto_switch = VALUES(auto_switch), emotion_follow = VALUES(emotion_follow),
                day_preset = VALUES(day_preset), night_preset = VALUES(night_preset),
                switch_at = VALUES(switch_at)
            """)
    int upsertCurrent(@Param("userId") Long userId,
                      @Param("preset") String preset,
                      @Param("dark") int dark,
                      @Param("fontScale") java.math.BigDecimal fontScale,
                      @Param("wallpaperId") Long wallpaperId,
                      @Param("mode") String mode,
                      @Param("opacity") int opacity,
                      @Param("blur") int blur,
                      @Param("fit") String fit,
                      @Param("autoSwitch") int autoSwitch,
                      @Param("emotionFollow") int emotionFollow,
                      @Param("dayPreset") String dayPreset,
                      @Param("nightPreset") String nightPreset,
                      @Param("switchAt") String switchAt);

    // ---------------- 自定义配色 ----------------

    @Select("""
            SELECT id, name, base_hue, tokens, contrast_pass, created_at
            FROM custom_palette WHERE user_id = #{userId} AND deleted = 0
            ORDER BY id DESC
            """)
    List<Map<String, Object>> palettes(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM custom_palette WHERE user_id = #{userId} AND deleted = 0")
    int countPalettes(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO custom_palette (user_id, name, base_hue, tokens, contrast_pass, created_at)
            VALUES (#{userId}, #{name}, #{hue}, #{tokens}, #{pass}, NOW(3))
            """)
    int insertPalette(@Param("userId") Long userId,
                      @Param("name") String name,
                      @Param("hue") int hue,
                      @Param("tokens") String tokens,
                      @Param("pass") int pass);

    @Update("""
            UPDATE custom_palette SET name = #{name}, tokens = #{tokens}, contrast_pass = #{pass}
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int updatePalette(@Param("userId") Long userId,
                      @Param("id") Long id,
                      @Param("name") String name,
                      @Param("tokens") String tokens,
                      @Param("pass") int pass);

    @Delete("""
            UPDATE custom_palette SET deleted = 1 WHERE id = #{id} AND user_id = #{userId}
            """)
    int deletePalette(@Param("userId") Long userId, @Param("id") Long id);

    @Select("""
            SELECT tokens FROM custom_palette WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    String paletteTokens(@Param("userId") Long userId, @Param("id") Long id);
}
