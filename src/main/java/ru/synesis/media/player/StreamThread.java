package ru.synesis.media.player;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;
import java.util.Calendar;
import java.util.Random;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.MenuBar;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.Stage;

import javax.imageio.ImageIO;

/**
 * <p>Thread for the Player which gets Images from motion jpeg (multipart/x-mixed-replace) stream through VideoSource 
 * and updates UI with those images.</p>
 * <p>Also contains methods to get statistical information about a stream like: frames count, bytes count, bandwidth, etc.
 * 
 * @author Arseny Kovalchuk<br/><a href="http://www.linkedin.com/in/arsenykovalchuk/">LinkedIn&reg; Profile</a>
 *
 */
public class StreamThread extends Thread {

    private Stage stage;
    private Scene scene;
    private ImageView imageView;
    private MenuBar menuBar;
    private String urlString;
    private String username;
    private String password;
    private StreamEventHandler<StreamEvent> onErrorEventHandler;
    private StreamEventHandler<StreamEvent> onStatsEventHandler;

    private int errorFrameCount;
    private int frameCount;
    private Calendar startDate;
    private long bytesRead;

    public StreamThread(String urlString, Stage stage, Scene scene, MenuBar menuBar, ImageView imageView) {
        super("");
        this.urlString = urlString;
        this.stage = stage;
        this.scene = scene;
        this.menuBar = menuBar;
        this.imageView = imageView;
    }

    public static void main(String[] args) {
        StreamThread streamThread = new StreamThread(null,null,null,null,null);
//        getImage();
        streamThread.getImage3();

    }

   static Socket socket;

    private static byte[] getImage(){

        try {
            String CRLF = "\r\n"; // Line separator required by multipart/form-data.

            if (socket == null){
                String hostname = "localhost";
                int port = 8080;

                InetAddress addr = InetAddress.getByName(hostname);
                socket = new Socket(addr, port);
                socket.setTcpNoDelay(true);
                socket.setReceiveBufferSize(1024*100*1024);

                // Send headers
                BufferedWriter wr =
                        new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF8"));

                //下面可用
                String param = "GET /download HTTP/1.1" +CRLF+
                        "Host: localhost:8080" +CRLF+
                        CRLF;
                wr.write(param);
                wr.flush();
            }


            InputStream inputStream = socket.getInputStream();
            byte[] body = new byte[1024*100];
            int len = 0;
            ByteBuffer headerBuffer = ByteBuffer.allocate(1024*100*10);
            int lineStartIndex = 0;
            int readStartIndex = 0;
            int headerEndIndex = 0;
            int previousCRLF = 0;
            //read header
            int bodyLength = 0;
            boolean headEnd = false;
            //如果body第一次就读取到所有数据，通过readStartIndex < buffer.position()判断是否继续解析header
            while(!headEnd && (len = inputStream.read(body))!=-1){
                headerBuffer.put(body,0,len);
                while (readStartIndex < headerBuffer.position()){
                    int dataPosition = headerBuffer.position();
                    int indexCRLF = indexCRLF(headerBuffer.array(),readStartIndex,dataPosition);
                    if (indexCRLF != -1){
                        //indexCRLF - previousCRLF ==2 表示两次换行符\n的距离等于2，意味着两个换行符是连续的，header结束
                        if (previousCRLF !=0 && (indexCRLF - previousCRLF)==2){
                            headerEndIndex = indexCRLF;
                            readStartIndex = indexCRLF + 1;
//                            System.out.println("header end index2:"+headerEndIndex);
                            headEnd = true;
                            break;
                        }else {
                            //连续读到两个换行符，意味着header结束
                            int nextCRLF = indexCRLF(headerBuffer.array(),indexCRLF+1,indexCRLF+3);
                            if (nextCRLF != -1){
                                //连续找到两个换行符，第一个换行符之前的数据还未打印,打印最后一个header
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
//                                System.out.println("new Line:"+newLine);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                headerEndIndex = nextCRLF;
                                readStartIndex = headerEndIndex + 1;
//                                System.out.println("header end index:"+headerEndIndex);
                                headEnd = true;
                                break;
                            }else {
                                //未找到第二个换行符，可能是因为读到\r就无数据了，通过上面indexCRLF - previousCRLF ==2判断是否连续读到换行
                                previousCRLF = indexCRLF;
                                readStartIndex = indexCRLF + 1;
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                //下一行的起点
                                lineStartIndex = readStartIndex;
                                System.out.println("new Line:"+newLine);
                            }
                        }
                    }else {
                        //可能只读到\r就无数据了
                        readStartIndex = dataPosition;
                    }
                }
            }

            //先把body已经读取的部分数据读出来
            ByteBuffer bodyBuffer = ByteBuffer.allocate(1024*100*10);
            byte[] bodyByte = Arrays.copyOfRange(headerBuffer.array(),headerEndIndex+1,headerBuffer.position());
            bodyBuffer.put(bodyByte);
            int alreadyReadBodyLen = bodyByte.length;
            if (alreadyReadBodyLen < bodyLength){
                //body数据还未读完
                byte[] bodyTemp = new byte[1024];
                while ((len = inputStream.read(bodyTemp))!=-1){
                    bodyBuffer.put(bodyTemp,0,len);
                    alreadyReadBodyLen += len;
                    if (alreadyReadBodyLen == bodyLength){
                        break;
                    }
                }
            }



            byte[] allBodyByte = Arrays.copyOfRange(bodyBuffer.array(),0,alreadyReadBodyLen);

//            System.out.println("bodyByte:"+new String(bodyByte, "utf-8"));

//            System.out.println("长度："+len);
            String content = new String(allBodyByte, "utf-8");
//            System.out.println(response);
//            String content = response.substring(response.indexOf("{"));
//            System.out.println(content);
            JSONObject json = null;
            try {
                 json = JSON.parseObject(content);
            }catch (Exception e){
                e.printStackTrace();
            }
            String jsonBody = json.getString("body");
            // 使用Base64解码器解码字符串
            byte[] decodedBytes = Base64.getDecoder().decode(jsonBody);
//            Random random = new Random();
//            File outputFile = new File("/Users/linsong.chen/Downloads/image/outputImage_"+ random.nextInt(100000) +".jpg");
//            FileOutputStream os = new FileOutputStream(outputFile);
//            os.write(decodedBytes);
//            os.flush();
//            os.close();

//            System.out.println(json.toJSONString());
//            socket.close();
            return decodedBytes;
        }
        catch (Exception e) {
            e.printStackTrace();
        }
        return null;

    }


    private static byte[] getImage2(){

        try {
            String CRLF = "\r\n"; // Line separator required by multipart/form-data.

            if (socket == null){
                String hostname = "localhost";
                int port = 8080;

                InetAddress addr = InetAddress.getByName(hostname);
                socket = new Socket(addr, port);
                socket.setTcpNoDelay(true);
                socket.setReceiveBufferSize(1024*100*1024);

                // Send headers
                BufferedWriter wr =
                        new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF8"));

                //下面可用
                String param = "GET /download2 HTTP/1.1" +CRLF+
                        "Host: localhost:8080" +CRLF+
                        CRLF;
                wr.write(param);
                wr.flush();
            }


            InputStream inputStream = socket.getInputStream();
            byte[] body = new byte[1024*100];
            int len = 0;
            ByteBuffer headerBuffer = ByteBuffer.allocate(1024*100*10);
            int lineStartIndex = 0;
            int readStartIndex = 0;
            int headerEndIndex = 0;
            int previousCRLF = 0;
            //read header
            int bodyLength = 0;
            boolean headEnd = false;
            boolean isChunked = false;
            //如果body第一次就读取到所有数据，通过readStartIndex < buffer.position()判断是否继续解析header
            while(!headEnd && (len = inputStream.read(body))!=-1){
                headerBuffer.put(body,0,len);
                while (readStartIndex < headerBuffer.position()){
                    int dataPosition = headerBuffer.position();
                    int indexCRLF = indexCRLF(headerBuffer.array(),readStartIndex,dataPosition);
                    if (indexCRLF != -1){
                        //indexCRLF - previousCRLF ==2 表示两次换行符\n的距离等于2，意味着两个换行符是连续的，header结束
                        if (previousCRLF !=0 && (indexCRLF - previousCRLF)==2){
                            headerEndIndex = indexCRLF;
                            readStartIndex = indexCRLF + 1;
//                            System.out.println("header end index2:"+headerEndIndex);
                            headEnd = true;
                            break;
                        }else {
                            //连续读到两个换行符，意味着header结束
                            int nextCRLF = indexCRLF(headerBuffer.array(),indexCRLF+1,indexCRLF+3);
                            if (nextCRLF != -1){
                                //连续找到两个换行符，第一个换行符之前的数据还未打印,打印最后一个header
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
                                System.out.println("new Line:"+newLine);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                boolean chunked = isChunked(newLine);
                                if (chunked){
                                    isChunked = true;
                                }
                                headerEndIndex = nextCRLF;
                                readStartIndex = headerEndIndex + 1;
//                                System.out.println("header end index:"+headerEndIndex);
                                headEnd = true;
                                break;
                            }else {
                                //未找到第二个换行符，可能是因为读到\r就无数据了，通过上面indexCRLF - previousCRLF ==2判断是否连续读到换行
                                previousCRLF = indexCRLF;
                                readStartIndex = indexCRLF + 1;
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                boolean chunked = isChunked(newLine);
                                if (chunked){
                                    isChunked = true;
                                }
                                //下一行的起点
                                lineStartIndex = readStartIndex;
                                System.out.println("new Line:"+newLine);
                            }
                        }
                    }else {
                        //可能只读到\r就无数据了
                        readStartIndex = dataPosition;
                    }
                }
            }


            int chunkedLenEndIndex = indexCRLF(headerBuffer.array(),headerEndIndex+1,headerBuffer.position());
            if (chunkedLenEndIndex == -1){
                byte[] tempRead = new byte[10];
                while ((len = inputStream.read(tempRead))!=-1){
                    headerBuffer.put(tempRead,0,len);
                    chunkedLenEndIndex = indexCRLF(headerBuffer.array(),headerEndIndex+1,headerBuffer.position());
                    if (chunkedLenEndIndex != -1){
                        break;
                    }
                }
            }
            //解析chunked长度
            byte[] chunkedHexLenBytes = Arrays.copyOfRange(headerBuffer.array(),headerEndIndex+1,chunkedLenEndIndex-1);
            //16进制转10进制
            String hexString = bytesToHex(chunkedHexLenBytes);
            int chunkedLenBytes = Integer.parseInt(hexString, 16);

                //先把body已经读取的部分数据读出来
            ByteBuffer chubkedBodyBuffer = ByteBuffer.allocate(1024*100*10);

            byte[] bodyByte = Arrays.copyOfRange(headerBuffer.array(),chunkedLenEndIndex+1,headerBuffer.position());

            chubkedBodyBuffer.put(bodyByte);


            int alreadyReadBodyLen = bodyByte.length;
            if (alreadyReadBodyLen < chunkedLenBytes){
                //body数据还未读完
                byte[] bodyTemp = new byte[1024];
                while ((len = inputStream.read(bodyTemp))!=-1){
                    chubkedBodyBuffer.put(bodyTemp,0,len);
                    alreadyReadBodyLen += len;
                    if (alreadyReadBodyLen >= chunkedLenBytes){

                        //可能有下一个chunked的数据
                        ByteBuffer newChubkedBodyBuffer = ByteBuffer.allocate(1024*100*10);
                        byte[] newChubkedBodyByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),chunkedLenBytes,chubkedBodyBuffer.position());
                        newChubkedBodyBuffer.put(newChubkedBodyByte);

                        //获取当前chunked的数据
                        byte[] allBodyByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),0,chunkedLenBytes);
                        System.out.println("chunked数据:"+new String(allBodyByte, "utf-8"));

                        //下一个chunked
                        chubkedBodyBuffer = newChubkedBodyBuffer;
                    }else {
                        byte[] endByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),chubkedBodyBuffer.position()-1,chubkedBodyBuffer.position());
                        if (endByte[0] == '\n'){
                            endByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),chubkedBodyBuffer.position()-2,chubkedBodyBuffer.position()-1);
                            if (endByte[0] == '\r'){
                                System.out.println("http响应结束");
                                break;
                            }
                        }
                    }
                }
            }






//
//            System.out.println("chunked数据:"+new String(allBodyByte, "utf-8"));

//            String content = new String(allBodyByte, "utf-8");
//            JSONObject json = null;
//            try {
//                json = JSON.parseObject(content);
//            }catch (Exception e){
//                e.printStackTrace();
//            }
//            String jsonBody = json.getString("body");
//            // 使用Base64解码器解码字符串
//            byte[] decodedBytes = Base64.getDecoder().decode(jsonBody);
//            Random random = new Random();
//            File outputFile = new File("/Users/linsong.chen/Downloads/image/outputImage_"+ random.nextInt(100000) +".jpg");
//            FileOutputStream os = new FileOutputStream(outputFile);
//            os.write(decodedBytes);
//            os.flush();
//            os.close();

//            System.out.println(json.toJSONString());
//            socket.close();
            return null;
        }
        catch (Exception e) {
            e.printStackTrace();
        }
        return null;

    }

    static boolean isAlreadySetWidth = false;

    private  void live(byte[] img){
        setWidth(img);
        refreshImg(img);

    }

    private  void refreshImg(byte[] img){
        try {
            Thread.yield();

            if (img == null){
               return;
            }

            try (InputStream is = new ByteArrayInputStream(img)) {
                final Image image = new Image(is);

                frameCount++;
                bytesRead += img.length;

                if (!image.isError()) {
                    Platform.runLater(new Runnable() {
                        public void run() {
                            imageView.setImage(image);
                        }
                    });
                } else {
                    errorFrameCount++;
                }

            }
            if (onStatsEventHandler != null /*&& frameCount % 15 == 0*/) {
                onStatsEventHandler.handle(new StreamEvent() {
                    @Override
                    public String getMessage() {
                        return "";
                    }

                    @Override
                    public StreamThread getStreamThread() {
                        return StreamThread.this;
                    }

                });
            }

        } catch (IOException e) {
            if (e.getCause() instanceof InterruptedException) {
                // do nothing, just stop execution.
            } else {
                throw new RuntimeException(e);
            }
        }
    }

    private  void setWidth(byte[] img){
        if (!isAlreadySetWidth){
            startDate = Calendar.getInstance();
            // get first image to calculate dimensions for stage
            // for some reason, jfx Image didn'r return real image height for me ^)
            // so, I decided to use BufferedImage to get image dimensions
            byte[] imgBytes = img;
            try (InputStream is = new ByteArrayInputStream(imgBytes)) {
                final BufferedImage image = ImageIO.read(is);
                Platform.runLater(new Runnable() {
                    public void run() {
                        try {
                            double h = menuBar.getHeight() + image.getHeight();
                            double w = image.getWidth();
                            stage.setWidth(w);
                            stage.setHeight(h);
                            isAlreadySetWidth = true;
                        }catch (Exception e){
                            e.printStackTrace();
                        }
                    }
                });
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
    }

    private byte[] getImage3(){

        try {
            String CRLF = "\r\n"; // Line separator required by multipart/form-data.

            if (socket == null){
                String hostname = "localhost";
                int port = 8080;

                InetAddress addr = InetAddress.getByName(hostname);
                socket = new Socket(addr, port);
                socket.setTcpNoDelay(true);
                socket.setReceiveBufferSize(1024*100*1024);

                // Send headers
                BufferedWriter wr =
                        new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF8"));

                //下面可用
                String param = "GET /download3 HTTP/1.1" +CRLF+
                        "Host: localhost:8080" +CRLF+
                        CRLF;
                wr.write(param);
                wr.flush();
            }


            InputStream inputStream = socket.getInputStream();
            byte[] body = new byte[1024*100];
            int len = 0;
            ByteBuffer headerBuffer = ByteBuffer.allocate(1024*100*10);
            int lineStartIndex = 0;
            int readStartIndex = 0;
            int headerEndIndex = 0;
            int previousCRLF = 0;
            //read header
            int bodyLength = 0;
            boolean headEnd = false;
            boolean isChunked = false;
            //如果body第一次就读取到所有数据，通过readStartIndex < buffer.position()判断是否继续解析header
            while(!headEnd && (len = inputStream.read(body))!=-1){
                headerBuffer.put(body,0,len);
                while (readStartIndex < headerBuffer.position()){
                    int dataPosition = headerBuffer.position();
                    int indexCRLF = indexCRLF(headerBuffer.array(),readStartIndex,dataPosition);
                    if (indexCRLF != -1){
                        //indexCRLF - previousCRLF ==2 表示两次换行符\n的距离等于2，意味着两个换行符是连续的，header结束
                        if (previousCRLF !=0 && (indexCRLF - previousCRLF)==2){
                            headerEndIndex = indexCRLF;
                            readStartIndex = indexCRLF + 1;
//                            System.out.println("header end index2:"+headerEndIndex);
                            headEnd = true;
                            break;
                        }else {
                            //连续读到两个换行符，意味着header结束
                            int nextCRLF = indexCRLF(headerBuffer.array(),indexCRLF+1,indexCRLF+3);
                            if (nextCRLF != -1){
                                //连续找到两个换行符，第一个换行符之前的数据还未打印,打印最后一个header
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
                                System.out.println("new Line:"+newLine);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                boolean chunked = isChunked(newLine);
                                if (chunked){
                                    isChunked = true;
                                }
                                headerEndIndex = nextCRLF;
                                readStartIndex = headerEndIndex + 1;
//                                System.out.println("header end index:"+headerEndIndex);
                                headEnd = true;
                                break;
                            }else {
                                //未找到第二个换行符，可能是因为读到\r就无数据了，通过上面indexCRLF - previousCRLF ==2判断是否连续读到换行
                                previousCRLF = indexCRLF;
                                readStartIndex = indexCRLF + 1;
                                String newLine = new String(headerBuffer.array(),lineStartIndex,indexCRLF-lineStartIndex-1);
                                Integer bodyLen = getContentLength(newLine);
                                if (bodyLen != null){
                                    bodyLength = bodyLen;
                                }
                                boolean chunked = isChunked(newLine);
                                if (chunked){
                                    isChunked = true;
                                }
                                //下一行的起点
                                lineStartIndex = readStartIndex;
                                System.out.println("new Line:"+newLine);
                            }
                        }
                    }else {
                        //可能只读到\r就无数据了
                        readStartIndex = dataPosition;
                    }
                }
            }


            int chunkedLenEndIndex = indexCRLF(headerBuffer.array(),headerEndIndex+1,headerBuffer.position());
            if (chunkedLenEndIndex == -1){
                byte[] tempRead = new byte[10];
                while ((len = inputStream.read(tempRead))!=-1){
                    headerBuffer.put(tempRead,0,len);
                    chunkedLenEndIndex = indexCRLF(headerBuffer.array(),headerEndIndex+1,headerBuffer.position());
                    if (chunkedLenEndIndex != -1){
                        break;
                    }
                }
            }
            //解析chunked长度
            byte[] chunkedHexLenBytes = Arrays.copyOfRange(headerBuffer.array(),headerEndIndex+1,chunkedLenEndIndex-1);
            //16进制转10进制
            String hexString = bytesToHex(chunkedHexLenBytes);
            int chunkedLenBytes = Integer.parseInt(hexString, 16);

            //先把body已经读取的部分数据读出来
            ByteBuffer chubkedBodyBuffer = ByteBuffer.allocate(1024*100*10);

            byte[] bodyByte = Arrays.copyOfRange(headerBuffer.array(),chunkedLenEndIndex+1,headerBuffer.position());
            chubkedBodyBuffer.put(bodyByte);


            //跟踪已经读取的下标位置
            int readBodyStartIndex = 0;
            int alreadyReadBodyLen = bodyByte.length;
            boolean isEnd = false;
            if (alreadyReadBodyLen < chunkedLenBytes){
                //body数据还未读完
                byte[] bodyTemp = new byte[1024];
                int readIndexCRLFAfterContent = 0;
                while (!isEnd && (len = inputStream.read(bodyTemp))!=-1){
                    chubkedBodyBuffer.put(bodyTemp,0,len);
                    alreadyReadBodyLen += len;
                    while (readBodyStartIndex <= chubkedBodyBuffer.position()){
                        if (chunkedLenBytes == 0){
                            int crlfIndex = indexCRLF(chubkedBodyBuffer.array(),readBodyStartIndex,chubkedBodyBuffer.position());
                            if (crlfIndex == -1){
                                //未读到crlf时 需要读取更错数据
                                break;
                            }else {
                                readBodyStartIndex = crlfIndex+1;
                                if (readIndexCRLFAfterContent == 0){
                                    //读到了内容后面紧接着的crlf
                                    readIndexCRLFAfterContent = crlfIndex;
                                    continue;
                                }else {
                                    chunkedLenBytes = getContentLen(chubkedBodyBuffer,readIndexCRLFAfterContent+1,crlfIndex-1);
                                    if (chunkedLenBytes == 0){
                                        System.out.println("chunked长度等于0，http响应结束");
                                        //0后面其实还跟着两个CRLF
                                        isEnd = true;
                                        break;
                                    }
                                }
                            }
                        }

                        //readBodyStartIndex是除去\r\n和长度后的第一个字符下标
                        if ((alreadyReadBodyLen-readBodyStartIndex) >= chunkedLenBytes){

                            //可能有下一个chunked的数据
                            ByteBuffer newChubkedBodyBuffer = ByteBuffer.allocate(1024*100*10);
                            byte[] newChubkedBodyByte = null;
                            try {
                                newChubkedBodyByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),readBodyStartIndex+chunkedLenBytes,chubkedBodyBuffer.position());
                            }catch (Exception e){
                                e.printStackTrace();
                                System.out.println();
                                throw e;
                            }
                            newChubkedBodyBuffer.put(newChubkedBodyByte);

                            //获取当前chunked的数据
                            byte[] allBodyByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),readBodyStartIndex,readBodyStartIndex+chunkedLenBytes);
//                            System.out.println("chunked数据:"+new String(allBodyByte, "utf-8"));
//                            System.out.println("chunked数据长度:"+allBodyByte.length);
//                            writeToFile(allBodyByte);
                            byte[] img = parseJson(allBodyByte);
                            if (img == null){
                                img = allBodyByte;
                            }
                            live(img);

                            //下一个chunked
                            chubkedBodyBuffer = newChubkedBodyBuffer;
                            alreadyReadBodyLen = newChubkedBodyByte.length;
                            chunkedLenBytes = 0;
                            readIndexCRLFAfterContent = 0;
                            readBodyStartIndex = 0;
                        }else {
                            //读取更多数据
                            break;
                        }
                    }
                }
            }
            return null;
        }
        catch (Exception e) {
            e.printStackTrace();
        }
        return null;

    }

    int lastCount = 0;

    private byte[] parseJson(byte[] bytes) throws UnsupportedEncodingException {
        String content = new String(bytes, "utf-8");
        JSONObject json;
        try {
            json = JSON.parseObject(content);
        }catch (Exception e){
            e.printStackTrace();
            return null;
        }
        String jsonBody = json.getString("body");
        Integer count = json.getInteger("count");
        if (lastCount+1 !=count ){
            System.out.println("chunked数据长度:"+bytes.length+" 缺失顺序:"+lastCount+1);
        }
        lastCount = count;
        System.out.println("chunked数据长度:"+bytes.length+" 顺序:"+count);
        // 使用Base64解码器解码字符串
        byte[] decodedBytes = Base64.getDecoder().decode(jsonBody);
//        writeToFile2(decodedBytes,count);
        return decodedBytes;
    }

    private static void writeToFile2(byte[] image,int count){
        Random random = new Random();
        File outputFile = new File("/Users/linsong.chen/Downloads/image/outputImage_"+ count +".jpg");
        try {
            FileOutputStream os = new FileOutputStream(outputFile);
            os.write(image);
            os.flush();
            os.close();
        } catch (FileNotFoundException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void writeToFile(byte[] image){
        Random random = new Random();
        File outputFile = new File("/Users/linsong.chen/Downloads/image/outputImage_"+ random.nextInt(100000) +".jpg");
        try {
            FileOutputStream os = new FileOutputStream(outputFile);
            os.write(image);
            os.flush();
            os.close();
        } catch (FileNotFoundException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static int getContentLen(ByteBuffer chubkedBodyBuffer,int from,int to){
        //解析chunked长度
        byte[] chunkedHexLenBytes = Arrays.copyOfRange(chubkedBodyBuffer.array(),from,to);
        //16进制转10进制
        String hexString = bytesToHex(chunkedHexLenBytes);
        int chunkedLenBytes = Integer.parseInt(hexString, 16);
        return chunkedLenBytes;
    }

    private  static boolean isEndChunked(ByteBuffer chubkedBodyBuffer){
        byte[] endByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),chubkedBodyBuffer.position()-1,chubkedBodyBuffer.position());
        if (endByte[0] == '\n'){
            endByte = Arrays.copyOfRange(chubkedBodyBuffer.array(),chubkedBodyBuffer.position()-2,chubkedBodyBuffer.position()-1);
            if (endByte[0] == '\r'){
                System.out.println("http响应结束");
                return true;
            }
        }
        return false;
    }

    // 将byte数组转换为16进制字符串
    public static String bytesToHex(byte[] bytes) {
        StringBuilder hexString = new StringBuilder();
        for (byte b : bytes) {
            char c = (char) b;
            hexString.append(c);
        }
        return hexString.toString();
    }

    private static boolean isChunked(String header){
        String lengthHeader = header.toLowerCase();
        if (lengthHeader.contains("transfer-encoding")){
            String chunked = lengthHeader.substring(lengthHeader.indexOf(":")+1).trim();
            return "chunked".equals(chunked);
        }
        return false;
    }

    private static Integer getContentLength(String header){
        String lengthHeader = header.toLowerCase();
        if (lengthHeader.contains("content-length")){
            System.out.println("解析长度："+lengthHeader);
            int len = Integer.parseInt(lengthHeader.substring(lengthHeader.indexOf(":")+1).trim());
            return len;
        }
        return null;
    }

    /**
     * 返回\n的下标
     * */

    private static int indexCRLF(byte[] bytes, int startIndex,int end){
        for (int i = startIndex;i < end && i < bytes.length;i++){
            if (bytes[i] == (int)'\n'){
                if (bytes[i-1] == '\r'){
                    return i;
                }
                //return i;
            }
        }
        return -1;
    }

    public void startLive(){

        try {
            getImage3();
        } catch (Exception e) {
            e.printStackTrace();
            String stackTrace = null;
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream(); PrintStream ps = new PrintStream(baos)) {
                e.printStackTrace(ps);
                stackTrace = baos.toString();
            } catch (IOException e1) {
                e1.printStackTrace();
            }
            final String message = stackTrace;
            onErrorEventHandler.handle(new StreamEvent() {
                @Override
                public String getMessage() {
                    return message;
                }
                @Override
                public StreamThread getStreamThread() {
                    return StreamThread.this;
                }

            });
        } finally {
        }

    }

    @Override
    public void run() {
        startLive();
    }

    private void startLive1(){
        try {
            // if parseURL has detected user:password in the URL, we initiate a VideoSource with
            // appropriate username and password

            synchronized (this) {
                startDate = Calendar.getInstance();
            }
            // get first image to calculate dimensions for stage
            // for some reason, jfx Image didn'r return real image height for me ^)
            // so, I decided to use BufferedImage to get image dimensions
            byte[] imgBytes = getImage();
            try (InputStream is = new ByteArrayInputStream(imgBytes)) {
                final BufferedImage image = ImageIO.read(is);
                Platform.runLater(new Runnable() {
                    public void run() {
                        double h = menuBar.getHeight() + image.getHeight();
                        double w = image.getWidth();
                        stage.setWidth(w);
                        stage.setHeight(h);
                    }
                });
            }

            while (true){
                // main loop, which updates ImageView with JPEG frames
                try {
                    Thread.yield();
                    byte[] img = getImage();
                    if (img == null){
                        continue;
                    }

                    try (InputStream is = new ByteArrayInputStream(img)) {
                        final Image image = new Image(is);

                        synchronized (this) {
                            frameCount++;
                            bytesRead += img.length;
                        }
                        if (!image.isError()) {
                            Platform.runLater(new Runnable() {
                                public void run() {
                                    imageView.setImage(image);
                                }
                            });
                        } else {
                            synchronized (this) {
                                errorFrameCount++;
                            }
                        }

                    }
                    if (onStatsEventHandler != null /*&& frameCount % 15 == 0*/) {
                        onStatsEventHandler.handle(new StreamEvent() {
                            @Override
                            public String getMessage() {
                                return "";
                            }

                            @Override
                            public StreamThread getStreamThread() {
                                return StreamThread.this;
                            }

                        });
                    }

                } catch (IOException e) {
                    if (e.getCause() instanceof InterruptedException) {
                        // do nothing, just stop execution.
                    } else {
                        throw e;
                    }
                }
            }
            //src.disconnect(); do it in finally

        } catch (Exception e) {
            e.printStackTrace();
            String stackTrace = null;
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream(); PrintStream ps = new PrintStream(baos)) {
                e.printStackTrace(ps);
                stackTrace = baos.toString();
            } catch (IOException e1) {
                e1.printStackTrace();
            }
            final String message = stackTrace;
            onErrorEventHandler.handle(new StreamEvent() {
                @Override
                public String getMessage() {
                    return message;
                }
                @Override
                public StreamThread getStreamThread() {
                    return StreamThread.this;
                }

            });
        } finally {
        }
    }

    public void parseURL() throws MalformedURLException {
        URL url = new URL(urlString);
        String[] parts = url.getAuthority().split("@");
        if (parts.length > 1) {
            String[] up = parts[0].split(":");
            if (up.length > 0) {
                username = up[0];
                password = up[1];
            }
        }
    }

    public void setOnErrorHandler(StreamEventHandler<StreamEvent> eventHandler) {
        this.onErrorEventHandler = eventHandler;
    }

    public void setOnStatsHandler(StreamEventHandler<StreamEvent> eventHandler) {
        this.onStatsEventHandler = eventHandler;
    }

    public String getTimeUp() {
        synchronized (this) {
            Calendar now = Calendar.getInstance();

            int days = now.get(Calendar.DAY_OF_YEAR) - startDate.get(Calendar.DAY_OF_YEAR);
            int hours = now.get(Calendar.HOUR_OF_DAY) - startDate.get(Calendar.HOUR_OF_DAY);
            int minutes = now.get(Calendar.MINUTE) - startDate.get(Calendar.MINUTE);
            int seconds = now.get(Calendar.SECOND)/* - startDate.get(Calendar.SECOND)*/;

            if (days <= 0) {
                return String.format("Time up:\t\t%1$d h %2$d m %3$d s", hours, minutes, seconds);
            } else {
                return String.format("Time up:\t\t%1$d d %2$d h %3$d m %4$d s", days, hours, minutes, seconds);
            }

        }
    }

    /**
     * Returns a number of images that couldn't get parsed by Java FX Image class
     * 
     * Note! Integer overflow
     * @return
     */
    public String getErrorFrameCount() {
        synchronized (this) {
            return String.format("Error frames:\t%d", errorFrameCount);
        }
    }

    /**
     * Returns total number of images got from camera
     * 
     * Note! Integer overflow
     * @return
     */
    public String getFrameCount() {
        synchronized (this) {
            return String.format("Frames:\t\t%d", frameCount);
        }
    }

    /**
     * Returns total bytes of images (only images, for count convenience)
     * 
     * Note! It's basic approximation which doesn't include protocol header's length. Only bytes of jpegs.
     * @return
     */
    public String getBytesRead() {
        synchronized (this) {
            if (bytesRead > 1024 * 1024 * 1024) {
                return String.format("Bytes read:\t%.2f Gb", ((double) bytesRead) / (1024 * 1024 * 1024));
            } else if (bytesRead > 1024 * 1024) {
                return String.format("Bytes read:\t%.2f Mb", ((double) bytesRead) / (1024 * 1024));
            } else {
                return String.format("Bytes read:\t%.2f Kb", ((double) bytesRead) / 1024);
            }
        }
    }

    /**
     * Returns average bandwidth.
     * 
     * Note! It's basic approximation which doesn't include protocol header's length. Only bytes of jpegs.
     * @return
     */
    public String getBandwidth() {
        synchronized (this) {
            Calendar now = Calendar.getInstance();
            long diff = (now.getTimeInMillis() - startDate.getTimeInMillis()) / 1000; /* seconds */
            return String.format("Bandwidth:\t%d Kbps", (bytesRead * 8 /* bits */) / 1000 / (diff == 0 ? 1 : diff));
        }
    }

}
