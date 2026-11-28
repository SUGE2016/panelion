package com.cloume.maps.flexibleKanban.controller;


import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.util.StreamUtils;
import java.nio.file.Files;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.config.S3Config;
import com.cloume.maps.flexibleKanban.utils.Consts;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.fileupload.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/file")
@Api(tags = "上传文件")
public class FileController {

    @Value(("#{'${s3.fileType}'.split(',')}"))
    private List<String> whiteFileTypeList;

    @Autowired
    private S3Config s3;




    private static void validateFileType(String type) {
        if (!Arrays.asList("script", "image", "zip").contains(type)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid file type");
        }
    }

    static File localFile(String type, String name) throws IOException {
        validateFileType(type);
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals("..")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid filename");
        }
        File root = new File(type).getCanonicalFile();
        File target = new File(root, name).getCanonicalFile();
        if (!target.toPath().startsWith(root.toPath())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid filename");
        }
        return target;
    }

    public static final List<String> imgTypes = Arrays.asList("jpg", "png");

    @PutMapping("upload")
    @ApiOperation(value = "上传文件")
    public RestResponse<?> upImg(@RequestParam MultipartFile file, @RequestParam String fileType, HttpServletRequest request) throws IOException {
        validateFileType(fileType);
        String suffix = ""; //文件格式类型
        if (file.getOriginalFilename().contains(".")) {
            String[] split = file.getOriginalFilename().split("\\.");
            suffix = split[split.length - 1];
        }
        if(!whiteFileTypeList.contains(suffix)){
            return RestResponse.bad(-200, "文件格式错误,请上传一下类型文件:" + whiteFileTypeList.toString());
        }
        String path = new File("").getCanonicalPath()+"/" + fileType;// 设定文件保存的目录
        File f = new File(path);
        if (!f.exists()) {
            f.mkdirs();
        }
        String newFileName = UUID.randomUUID() + "." + suffix;
        if(!file.isEmpty()){
            try {
                FileOutputStream fos = new FileOutputStream(path
                       +"/" + newFileName);
                InputStream in = file.getInputStream();
                int b = 0;
                while ((b = in.read()) != -1) {
                    fos.write(b);
                }
                fos.close();
                in.close();
            } catch (Exception e) {
                e.printStackTrace();
            }

        }
        JSONObject result = new JSONObject();
        result.put("src","/file/" + fileType + "?fileName=" + newFileName);
        result.put("size", file.getBytes().length/1024 + "KB");
        return RestResponse.good(result);
    }

    /**
     * 上传到对象存储（S3）
     * @param file
     * @param fileType
     * @return
     */
    @PutMapping("")
    public RestResponse<?> upload(@RequestParam MultipartFile file,@RequestParam String fileType) {
        validateFileType(fileType);
        if (file == null) {
            return RestResponse.bad(-1, "文件为空，请重新上传");
        }
        try {
            String suffix = ""; //文件格式类型
            if (file.getOriginalFilename().contains(".")) {
                String[] split = file.getOriginalFilename().split("\\.");
                suffix = split[split.length - 1];
            }
            if (!whiteFileTypeList.contains(suffix)) {
                return RestResponse.bad(-3, "不支持的文件类型，请勿上传！");
            }
            byte[] bytes = file.getBytes();
            String objectKey = s3.putBytes(
                    String.format("%s/%s-%s", fileType, UUID.randomUUID(), file.getOriginalFilename()),
                    bytes);
            JSONObject result = new JSONObject();
            result.put("src","/file/" + fileType + "?fileName=" + objectKey);
            result.put("size", Math.max(1, bytes.length/1024) + "KB");
            return RestResponse.good(result);
        } catch (Exception e) {
            log.error("文件上传失败：{}", e);
            if (storageDown(e)) {
                return RestResponse.bad(-2, "对象存储不可用");
            }
            return RestResponse.bad(-2, "文件上传异常，请联系管理员处理");
        }
    }

    @GetMapping("/download/{fileName}")
    public void download(HttpServletResponse response, @PathVariable("fileName") String fileName) {
        InputStream inputStream = null;
        try {
            inputStream = getFileInputStream(fileName);
            response.setHeader("Content-Disposition", "attachment;filename=" + URLEncoder.encode(fileName, "UTF-8"));
            IOUtils.copy(inputStream, response.getOutputStream());

        } catch (Exception E) {

        } finally {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    log.error(e.getMessage());
                }
            }
        }
    }

    /**
     * 获取js文件
     * @param fileName
     * @param response
     * @return
     */
    @GetMapping("/"+Consts.FileType.SCRIPT)
    public RestResponse<?> downloadScript(@RequestParam(defaultValue = "fileName") String fileName, HttpServletResponse response) {
        InputStream inputStream = null;
        StringBuffer sbf = new StringBuffer();
        try {
            inputStream = getFileInputStream(fileName);

            sbf.append(StreamUtils.copyToString(inputStream, StandardCharsets.UTF_8));

        } catch (Exception e) {
            log.warn("读脚本失败 {}: {}", fileName, e.toString());
            if (storageDown(e)) {
                return RestResponse.bad(-1, "对象存储不可用");
            }
            return RestResponse.bad(-1, "文件不存在");
        } finally {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    log.error(e.getMessage());
                }
            }
        }
        if (sbf.length() == 0) {
            return RestResponse.bad(-1, "文件不存在");
        }
        return RestResponse.good(sbf.toString());

    }

    /**
     * 读对象存储中的图片
     * @param fileName
     * @param response
     * @return
     */
    @GetMapping("/"+Consts.FileType.IMAGE)
    public RestResponse<?> downloadImage(@RequestParam(defaultValue = "fileName") String fileName, HttpServletResponse response) {
        InputStream inputStream = null;
        try {
            inputStream = getFileInputStream(fileName);

            String frontStr = "";
            String suffix = ""; //文件格式类型
            if (fileName.contains(".")) {
                String[] split = fileName.split("\\.");
                suffix = split[split.length - 1];
            }
            switch (suffix){
                case "png":
                    frontStr = "data:image/png;base64,";
                    break;
                case "jpg":
                    frontStr = "data:image/jpg;base64,";
                    break;
            }
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            BufferedImage image = ImageIO.read(inputStream);
            Graphics g = image.createGraphics();
            g.drawImage(image, 0, 0, null);
            g.dispose();
            ImageIO.write(image, suffix, outputStream);
            Base64.Encoder encoder = Base64.getEncoder();
            String base64Img = encoder.encodeToString(outputStream.toByteArray());
            return RestResponse.good(frontStr + base64Img);


        } catch (Exception E) {

        } finally {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    log.error(e.getMessage());
                }
            }
        }
        return RestResponse.bad(-1,"获取图片失败");

    }
    private static boolean storageDown(Exception e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = t.getMessage() == null ? "" : t.getMessage();
            if (m.contains("对象存储") || t instanceof java.net.ConnectException) {
                return true;
            }
        }
        return false;
    }

    private InputStream getFileInputStream(String fileName) throws Exception {
        return s3.getFileInputStream(fileName);
    }

    @GetMapping("/image" + Consts.FileType.IMAGE)
    public RestResponse<?> getImage(@RequestParam String fileName, HttpServletResponse response) throws IOException {
            File file = localFile(Consts.FileType.IMAGE, fileName);
            if (!file.exists()) {
                return RestResponse.bad(-1, "文件不存在");
            }
            String suffix = ""; //文件格式类型
            if (fileName.contains(".")) {
                String[] split = fileName.split("\\.");
                suffix = split[split.length - 1];
            }
            String frontStr = "";
            switch (suffix){
                case "png":
                    frontStr = "data:image/png;base64,";
                    break;
                case "jpg":
                    frontStr = "data:image/jpg;base64,";
                    break;
            }
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            BufferedImage image = ImageIO.read(file);
            Graphics g = image.createGraphics();
            g.drawImage(image, 0, 0, null);
            g.dispose();
            ImageIO.write(image, suffix, outputStream);
            Base64.Encoder encoder = Base64.getEncoder();
            String base64Img = encoder.encodeToString(outputStream.toByteArray());
            return RestResponse.good(frontStr + base64Img);

    }

    /**
     * @param fileName
     * @param response
     * @return
     * @throws IOException
     */
    @GetMapping("/script" + Consts.FileType.SCRIPT)
    public RestResponse<?> getJS(@RequestParam String fileName, HttpServletResponse response) throws IOException {
        File file = localFile(Consts.FileType.SCRIPT, fileName);
        if (!file.exists()) {
            return RestResponse.bad(-1, "文件不存在");
        }

        return RestResponse.good(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));

    }

    @GetMapping(value = "/path",produces = MediaType.IMAGE_JPEG_VALUE)
    public void getDataPath(@RequestParam String fileName,HttpServletResponse response) throws Exception {
        String[] result = fileName.split("/");
        response.setContentType(MediaType.IMAGE_JPEG_VALUE);
        response.setHeader("Content-disposition", "attachment; filename=" + result[result.length - 1]);
        FileCopyUtils.copy(s3.getFileInputStream(fileName), response.getOutputStream());
    }
}
