import echartsdemo from "../widgets/loopchart/Modal/echartsdemo.vue";
import wcskanban from "../widgets/loopchart/Modal/WcsKanban/WcsKanban.vue";

// 申明node port
const ports = {
    groups: {
        top: {
            position: "top",
            attrs: {
                circle: {
                    r: 4,
                    magnet: true,
                    stroke: "#5F95FF",
                    strokeWidth: 1,
                    fill: "#fff",
                    style: {
                        visibility: "hidden",
                    },
                },
            },
        },
        right: {
            position: "right",
            attrs: {
                circle: {
                    r: 4,
                    magnet: true,
                    stroke: "#5F95FF",
                    strokeWidth: 1,
                    fill: "#fff",
                    style: {
                        visibility: "hidden",
                    },
                },
            },
        },
        bottom: {
            position: "bottom",
            attrs: {
                circle: {
                    r: 4,
                    magnet: true,
                    stroke: "#5F95FF",
                    strokeWidth: 1,
                    fill: "#fff",
                    style: {
                        visibility: "hidden",
                    },
                },
            },
        },
        left: {
            position: "left",
            attrs: {
                circle: {
                    r: 4,
                    magnet: true,
                    stroke: "#5F95FF",
                    strokeWidth: 1,
                    fill: "#fff",
                    style: {
                        visibility: "hidden",
                    },
                },
            },
        },
    },
    items: [
        {
            id: 'top',
            group: "top",
        },
        {
            id: 'right',
            group: "right",
        },
        {
            id: 'bottom',
            group: "bottom",
        },
        {
            id: 'left',
            group: "left",
        },
    ],
};
export function customNodes() {
    /* 创建vue节点 */
    window.X6.Graph.registerNode("wcskanban", {
        inherit: "vue-shape",
        x: 200,
        y: 150,
        width: 150,
        height: 100,
        component: {
            template: `<wcskanban></wcskanban>`,
            components: {
                wcskanban,
            },
        },
    });
    window.X6.Graph.registerNode("echartsdemo", {
        inherit: "vue-shape",
        x: 200,
        y: 150,
        width: 300,
        height: 150,
        component: {
            template: `<echartsdemo></echartsdemo>`,
            components: {
                echartsdemo,
            },
        },
    });
    /*  */
    /*----------------------------------------------------------------------------------------------------- */
    /* mapInfo 页面自定义node节点 */

    // console.log('加载自定义类型节点');

    // 自定义区域类型节点
    window.X6.Shape.Rect.define({
        shape: "custom-area",
    });
    // 自定义文本类型节点
    window.X6.Shape.Rect.define({
        shape: "custom-text",
    });
    // 自定义图标类型节点
    window.X6.Shape.Rect.define({
        shape: "custom-icon",
    });
    // 自定义统计类型节点
    window.X6.Shape.Rect.define(
        {
            shape: "custom-statistics",
            x: 300,
            y: 100,
            width: 250,
            height: 75,

            attrs: {
                keybg: {
                    refX: 0,
                    refY: 0,
                    refWidth: "70%",
                    refHeight: "100%",
                    fill: "#183560",
                    strokeWidth: 0,
                },
                valuebg: {
                    refX: 0.5,
                    refY: 0,
                    refWidth: "30%",
                    refHeight: "100%",
                    fill: "#FFDB36",
                    strokeWidth: 0,
                },
                key: {
                    textWrap: {
                        text: "双击",
                        width: "45%",
                        height: "100%",
                        ellipsis: true, // 文本超出显示范围时，自动添加省略号
                        breakWord: true, // 是否截断单词
                    },
                    refX: "5%",
                    refY: "50%",
                    fill: "#fff",
                    fontSize: 30,
                    fontWeight: "600",
                    textAnchor: "start",
                    textVerticalAnchor: "middle",
                },
                value: {
                    text: "编辑",
                    refX: "60%",
                    refY: "50%",
                    fill: "#081D3B",
                    fontSize: 30,
                    fontWeight: "800",
                    textAnchor: "start",
                    textVerticalAnchor: "middle",
                },
            },
            markup: [
                {
                    tagName: "rect",
                    selector: "keybg",
                },
                {
                    tagName: "rect",
                    selector: "valuebg",
                },
                {
                    tagName: "text",
                    selector: "key",
                },
                {
                    tagName: "text",
                    selector: "value",
                },
            ],
        },
        true
    );
    // 自定义库位节点类型
    window.X6.Shape.Rect.define(
        {
            shape: "custom-node",
            attrs: {
                bg: {
                    refWidth: "100%",
                    refHeight: "100%",
                    fill: "#265DAE",
                    stroke: "#fff",
                    strokeWidth: 1,
                },
                // 产品颜色
                card: {
                    refX: 1,
                    refY: 1,
                    refWidth: "100%",
                    refWidth2: -2,
                    refHeight: "70%",
                    strokeWidth: 0,
                    zIndex: 0,
                },
                // 简称/产品号
                materialName: {
                    refX: "50%",
                    refY: "100%",
                    textAnchor: "middle",
                    textVerticalAnchor: "bottom",
                    fontSize: 11.5,
                    fill: "#fff",
                    direction: "rtl",
                    unicodeBidi: "bidi-override",
                    textWrap: {
                        text: "",
                        width: "100%",
                        height: "30%",
                        ellipsis: true, // 文本超出显示范围时，自动添加省略号
                        // whiteSpace: "nowrap",
                    },
                },
                // 库位号
                positionCode: {
                    text: "positionCode",
                    refX: 0.5,
                    refY: 40,
                    fontSize: 10,
                    fill: "#fff",
                    textAnchor: "middle",
                },
                // 车车
                car: {
                    xlinkHref: "",
                    refX: "50%",
                    refY: "40%",
                    xAlign: "middle",
                    yAlign: "middle",
                    width: 25,
                    height: 25,
                },
                // 方向箭头
                direction: {
                    xlinkHref: "",
                    width: 25,
                    height: 25,
                },
                // 任务超时...
                timeOut: {
                    xlinkHref: "",
                    refDx: -7,
                    refY: -7,
                    width: 14,
                    height: 14,
                },
                // 任务编号背景
                taskCodeBG: {
                    fill: "rgba(0,0,0,0)",
                    refX: "100%",
                    refY: "0",
                    xAlign: "middle",
                    yAlign: "middle",

                },
                taskCodeNum: {
                    refX: "100%",
                    refY: "0%",
                    textAnchor: "middle",
                    textVerticalAnchor: "middle",
                    width: 20,
                    height: 20,
                    fontSize: 23,
                },

            },
            markup: [
                {
                    tagName: "rect",
                    selector: "bg",
                },
                {
                    tagName: "rect",
                    selector: "card",
                },
                {
                    tagName: "text",
                    selector: "materialName",
                },
                {
                    tagName: "text",
                    selector: "containerCode",
                },
                {
                    tagName: "text",
                    selector: "materialCode",
                },
                {
                    tagName: "text",
                    selector: "positionCode",
                },
                {
                    tagName: "image",
                    selector: "car",
                },
                {
                    tagName: "image",
                    selector: "direction",
                },
                {
                    tagName: "image",
                    selector: "timeOut",
                },
                {
                    tagName: "circle",
                    selector: "taskCodeBG",
                    attrs: {
                        r: 13,  // 半径
                        strokeWidth: 0,
                        // fill: '#fff',
                        cursor: 'pointer',
                    },
                },
                {
                    tagName: "text",
                    selector: "taskCodeNum",
                },
            ],
        },
        true
    );


    /*----------------------------------------------------------------------------------------------------- */
    /* mapManagement 页面自定义node节点 */

    // 自定义node类型

    // 区域
    window.X6.Shape.Rect.define({
        shape: "custom-edit-area",
    });

    window.X6.Shape.Rect.define({
        shape: "custom-lane",
    });
    // 文本
    window.X6.Shape.Rect.define({
        shape: "node-text",
    });
    // 统计
    window.X6.Shape.Rect.define(
        {
            shape: "node-statistics",
            x: 200,
            y: 150,
            width: 300,
            height: 100,
            attrs: {
                keybg: {
                    refX: 0,
                    refY: 0,
                    refWidth: "50%",
                    refHeight: "100%",
                    fill: "#183560",
                    strokeWidth: 0,
                },
                valuebg: {
                    refX: 0.5,
                    refY: 0,
                    refWidth: "50%",
                    refHeight: "100%",
                    fill: "#FFDB36",
                    strokeWidth: 0,
                },
                key: {
                    textWrap: {
                        text: "双击",
                        width: "40%",
                        height: "100%",
                        ellipsis: true, // 文本超出显示范围时，自动添加省略号
                        breakWord: true, // 是否截断单词
                    },

                    refX: "50%",
                    refY: "50%",
                    fill: "#fff",
                    fontSize: 30,
                    fontWeight: "600",
                    textAnchor: "end",
                    textVerticalAnchor: "middle",
                },
                value: {
                    text: "编辑",
                    refX: "50%",
                    refY: "50%",
                    fill: "#081D3B",
                    fontSize: 30,
                    fontWeight: "600",
                    textAnchor: "start",
                    textVerticalAnchor: "middle",
                },
            },
            markup: [
                {
                    tagName: "rect",
                    selector: "keybg",
                },
                {
                    tagName: "rect",
                    selector: "valuebg",
                },
                {
                    tagName: "text",
                    selector: "key",
                },
                {
                    tagName: "text",
                    selector: "value",
                },
            ],
        },
        true
    );

    window.X6.Shape.Rect.define({
        shape: "general-list",
        x: 200,
        y: 150,
        width: 162,
        height: 54,
        attrs: {
            leftBg: {
                refX: 0,
                refY: 0,
                refWidth: "68%",
                refHeight: "100%",
                fill: "#081D3B",
                strokeWidth: 0,
            },
            rightBg: {
                refX: 0.68,
                refY: 0,
                refWidth: "32%",
                refHeight: "100%",
                fill: "#2EFF6F",
                strokeWidth: 0,
            },
            key: {
                text: "/",
                refX: '6%',
                refY2: '1%',
                fill: "#fff",
                fontSize: 14,
                textAnchor: "start",
                textVerticalAnchor: "middle",
            },
            value: {
                text: 0,
                refX: '84%',
                fill: "#081D3B",
                fontSize: 25,
                fontWeight: "bold",
                textAnchor: "middle",
                textVerticalAnchor: "middle",
            },
        },
        markup: [
            {
                tagName: "rect",
                selector: "leftBg",
            },
            {
                tagName: "text",
                selector: "key",
            },
            {
                tagName: "rect",
                selector: "rightBg",
            },
            {
                tagName: "text",
                selector: "value",
            },
        ],
    });

    /* 拉动控制循环 lopp编辑节点 开始*/
    // 自定义loop编辑图节点
    window.X6.Shape.Rect.define({
        shape: "loop-addnode",
        x: '',
        y: '',
        width: 64,
        height: 64,
        ports: ports,
        attrs: {
            bg: {
                refWidth: "50%",
                refHeight: "50%",
                fill: "#183560",
                stroke: "#183560",
                strokeWidth: 1,
            },
            // loop图的那三图片
            loopimg: {
                xlinkHref: "",
                refX: "50%",
                refY: "50%",
                xAlign: "middle",
                yAlign: "middle",
                width: 50,
                height: 50,
            },
            // loop图中的name和number
            // 简称/产品号
            cellName: {
                refX: "50%",
                refY: "100%",
                refY2: 5,
                textAnchor: "middle",
                textVerticalAnchor: "top",
                fontSize: 11.5,
                fill: "#183560",
                direction: "rtl",
                unicodeBidi: "bidi-override",
                textWrap: {
                    text: "",
                    width: "100%",
                    height: "30%",
                    ellipsis: true, // 文本超出显示范围时，自动添加省略号
                    // whiteSpace: "nowrap",
                },
            },
            cellNumber: {
                refX: "50%",
                refY: "100%",
                refY2: 30,
                textAnchor: "middle",
                textVerticalAnchor: "bottom",
                fontSize: 11.5,
                fill: "#183560",
                direction: "rtl",
                unicodeBidi: "bidi-override",
                textWrap: {
                    text: "",
                    width: "100%",
                    height: "30%",
                    ellipsis: true, // 文本超出显示范围时，自动添加省略号
                    // whiteSpace: "nowrap",
                },
            },
        },
        markup: [
            {
                tagName: "rect",
                selector: "bg",
            },
            {
                tagName: "image",
                selector: "loopimg",
            },
            {
                tagName: "text",
                selector: "cellName",
            },
            {
                tagName: "text",
                selector: "cellNumber",
            },
        ],
    });


    // 自定义loop编辑图节点
    window.X6.Shape.Rect.define({
        shape: "loop-editnode",
        x: '',
        y: '',
        width: 64,
        height: 64,
        ports: ports,
        attrs: {
            bg: {
                refWidth: "50%",
                refHeight: "50%",
                fill: "#183560",
                stroke: "#183560",
                strokeWidth: 1,
            },
            // loop图的那三图片
            loopimg: {
                xlinkHref: "",
                refX: "50%",
                refY: "50%",
                xAlign: "middle",
                yAlign: "middle",
                width: 50,
                height: 50,
            },
            // loop图中的name和number
            // 简称/产品号
            cellName: {
                refX: "50%",
                refY: "100%",
                refY2: 5,
                textAnchor: "middle",
                textVerticalAnchor: "top",
                fontSize: 11.5,
                fill: "#183560",
                direction: "rtl",
                unicodeBidi: "bidi-override",
                textWrap: {
                    text: "",
                    width: "100%",
                    height: "30%",
                    ellipsis: true, // 文本超出显示范围时，自动添加省略号
                    // whiteSpace: "nowrap",
                },
            },
            cellNumber: {
                refX: "50%",
                refY: "100%",
                refY2: 30,
                textAnchor: "middle",
                textVerticalAnchor: "bottom",
                fontSize: 11.5,
                fill: "#183560",
                direction: "rtl",
                unicodeBidi: "bidi-override",
                textWrap: {
                    text: "",
                    width: "100%",
                    height: "30%",
                    ellipsis: true, // 文本超出显示范围时，自动添加省略号
                    // whiteSpace: "nowrap",
                },
            },
        },
        markup: [
            {
                tagName: "rect",
                selector: "bg",
            },
            {
                tagName: "image",
                selector: "loopimg",
            },
            {
                tagName: "text",
                selector: "cellName",
            },
            {
                tagName: "text",
                selector: "cellNumber",
            },
        ],
    });
    // 自定义loop图边节点
    window.X6.Shape.Edge.define({
        // 边名称
        shape: 'loopcustom-edge',
        // 属性样式
        attrs: {
            line: {
                stroke: '#183560',
            },
        },
        // 默认标签
        labels: [
            {
                markup: [
                    {
                        tagName: 'image',
                        selector: 'loop_img',
                    },
                    {
                        tagName: 'text',
                        selector: 'label',
                    },


                ],
                attrs: {
                    label: {
                        fill: 'black',
                        fontSize: 14,
                        textAnchor: 'middle',
                        textVerticalAnchor: 'middle',
                        pointerEvents: 'none',
                    },
                    loop_img: {
                        fill: '#183560',
                        xlinkHref: "",
                        refX: "50%",
                        refY: "40%",
                        xAlign: "middle",
                        yAlign: "middle",
                        width: 25,
                        height: 25,
                        zIndex: 10,
                    },
                },
                position: {
                    distance: 60, // 绝对定位
                    options: {
                        absoluteDistance: true,
                    },
                },
            },
            {
                markup: [
                    {
                        tagName: 'image',
                        selector: 'loop_img',
                    },
                    {
                        tagName: 'text',
                        selector: 'label',
                    },


                ],
                attrs: {
                    label: {
                        fill: 'black',
                        fontSize: 14,
                        textAnchor: 'middle',
                        textVerticalAnchor: 'middle',
                        pointerEvents: 'none',
                    },
                    loop_img: {
                        fill: '#183560',
                        xlinkHref: "",
                        refX: "50%",
                        refY: "40%",
                        xAlign: "middle",
                        yAlign: "middle",
                        width: 25,
                        height: 25,
                        zIndex: 10,
                    },
                },
                position: {
                    distance: 0.7, // 绝对定位
                    options: {
                        absoluteDistance: true,
                    },
                },
            },
            {
                markup: [
                    {
                        tagName: 'image',
                        selector: 'loop_img',
                    },
                    {
                        tagName: 'text',
                        selector: 'label',
                    },


                ],
                attrs: {
                    label: {
                        fill: 'black',
                        fontSize: 14,
                        textAnchor: 'middle',
                        textVerticalAnchor: 'middle',
                        pointerEvents: 'none',
                    },
                    loop_img: {
                        fill: '#183560',
                        xlinkHref: "",
                        refX: "50%",
                        refY: "40%",
                        xAlign: "middle",
                        yAlign: "middle",
                        width: 25,
                        height: 25,
                        zIndex: 10,
                    },
                },
                position: {
                    distance: 0.8, // 绝对定位
                    options: {
                        absoluteDistance: true,
                    },
                },
            },

        ],
    })
    /* 拉动控制循环 lopp编辑节点 开始*/
}

